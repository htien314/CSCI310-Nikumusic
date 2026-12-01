'use strict';
const {test,before,after,beforeEach}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const {initializeTestEnvironment,assertFails,assertSucceeds}=require('@firebase/rules-unit-testing');
const {doc,setDoc,getDoc,updateDoc,serverTimestamp,collection,query,where,getDocs,writeBatch}=require('firebase/firestore');
let env;
before(async()=>{
 if(!process.env.FIRESTORE_EMULATOR_HOST) throw new Error('Local Firestore emulator required');
 env=await initializeTestEnvironment({projectId:'demo-trojan-waitlist',firestore:{rules:fs.readFileSync(path.join(__dirname,'../firestore.rules'),'utf8')}});
});
after(async()=>{if(env)await env.cleanup();});
const dbFor=uid=>env.authenticatedContext(uid).firestore();
const admin=fn=>env.withSecurityRulesDisabled(c=>fn(c.firestore()));
beforeEach(async()=>{
 await env.clearFirestore();
 await admin(async db=>{
  for(const uid of ['owner','member','student','other'])await setDoc(doc(db,`users/${uid}`),{nickname:uid});
  await setDoc(doc(db,'rides/ride'),{organizerId:'owner',participants:[{userId:'owner',displayName:'owner',acceptedAt:new Date(0)},
   {userId:'member',displayName:'member',acceptedAt:new Date(1)}],participantIds:['owner','member'],
   maxRiders:2,activityStatus:'ON_TIME',capacityStatus:'FULL',departureTime:new Date(Date.now()+86400000)});
 });
});
function submission(uid='student',status='WAITLISTED') {
 return {rideId:'ride',userId:uid,displayName:uid,message:'',status,createdAt:serverTimestamp(),updatedAt:serverTimestamp()};
}
const join=(uid='student')=>setDoc(doc(dbFor(uid),`rideWaitlists/ride_${uid}`),submission(uid));
const openSeat=()=>admin(db=>updateDoc(doc(db,'rides/ride'),{participants:[{userId:'owner',displayName:'owner',acceptedAt:new Date(0)}],participantIds:['owner'],capacityStatus:'OPEN'}));
test('full ride allows private waitlist entry without changing participants',async()=>{
 await assertSucceeds(join());
 const own=await getDoc(doc(dbFor('student'),'rideWaitlists/ride_student'));
 assert.equal(own.get('status'),'WAITLISTED');
 assert.equal((await getDoc(doc(dbFor('student'),'rides/ride'))).get('participants').length,2);
 await assertFails(getDoc(doc(dbFor('other'),'rideWaitlists/ride_student')));
 await assertSucceeds(getDocs(query(collection(dbFor('owner'),'rideWaitlists'),where('rideId','==','ride'))));
});
test('duplicate, anonymous, forged identity and membership writes are denied',async()=>{
 await join(); await assertFails(join());
 await assertFails(setDoc(doc(env.unauthenticatedContext().firestore(),'rideWaitlists/ride_other'),submission('other')));
 await assertFails(setDoc(doc(dbFor('other'),'rideWaitlists/ride_student'),submission()));
 await assertFails(updateDoc(doc(dbFor('student'),'rideWaitlists/ride_student'),{status:'ACCEPTED',updatedAt:serverTimestamp()}));
 await assertFails(updateDoc(doc(dbFor('student'),'rides/ride'),{participantIds:['owner','member','student']}));
});
test('open, departed, finished, own and joined rides cannot be waitlisted',async()=>{
 await assertFails(join('owner')); await assertFails(join('member'));
 await openSeat(); await assertFails(join());
 await admin(db=>updateDoc(doc(db,'rides/ride'),{capacityStatus:'FULL',participants:[{userId:'owner'},{userId:'member'}],departureTime:new Date(0)}));
 await assertFails(join());
 for(const activityStatus of ['CANCELLED','COMPLETED']) {
  await admin(db=>updateDoc(doc(db,'rides/ride'),{activityStatus,departureTime:new Date(Date.now()+86400000)}));
  await assertFails(join());
 }
});
test('only the waiting rider may leave, and they can rejoin',async()=>{
 await join();
 await assertFails(updateDoc(doc(dbFor('other'),'rideWaitlists/ride_student'),{status:'CANCELLED',updatedAt:serverTimestamp()}));
 await assertSucceeds(updateDoc(doc(dbFor('student'),'rideWaitlists/ride_student'),{status:'CANCELLED',updatedAt:serverTimestamp()}));
 await assertSucceeds(join());
});
test('seat reopening permits pending request, but still requires organizer approval',async()=>{
 await join();
 await assertFails(setDoc(doc(dbFor('student'),'joinRequests/ride_student'),submission('student','PENDING')));
 await openSeat();
 const student=dbFor('student'),promotion=writeBatch(student);
 promotion.set(doc(student,'joinRequests/ride_student'),submission('student','PENDING'));
 promotion.update(doc(student,'rideWaitlists/ride_student'),{status:'CANCELLED',updatedAt:serverTimestamp()});
 await assertSucceeds(promotion.commit());
 const owner=dbFor('owner'),batch=writeBatch(owner);
 batch.update(doc(owner,'joinRequests/ride_student'),{status:'ACCEPTED',updatedAt:serverTimestamp()});
 batch.update(doc(owner,'rides/ride'),{participants:[{userId:'owner',displayName:'owner',acceptedAt:new Date(0)},
  {userId:'student',displayName:'student',acceptedAt:new Date()}],participantIds:['owner','student'],capacityStatus:'FULL'});
 await assertSucceeds(batch.commit());
 assert.equal((await getDoc(doc(dbFor('student'),'joinRequests/ride_student'))).get('status'),'ACCEPTED');
});
test('capacity closure can enter waitlist but personal rejection cannot',async()=>{
 await admin(db=>setDoc(doc(db,'joinRequests/ride_student'),{...submission(),status:'REJECTED',closedReason:'RIDE_FULL',createdAt:new Date(),updatedAt:new Date()}));
 await assertSucceeds(join());
 await assertSucceeds(updateDoc(doc(dbFor('student'),'rideWaitlists/ride_student'),{status:'CANCELLED',updatedAt:serverTimestamp()}));
 await admin(db=>updateDoc(doc(db,'joinRequests/ride_student'),{status:'REJECTED',closedReason:null}));
 await assertFails(join());
});

test('waitlist records never appear in the legacy join-request inbox',async()=>{
 await join();
 const inbox=await assertSucceeds(getDocs(query(collection(dbFor('owner'),'joinRequests'),where('rideId','==','ride'))));
 assert.equal(inbox.size,0);
});
test('a capacity-closed request may become pending with an active waitlist when a seat opens',async()=>{
 await admin(db=>setDoc(doc(db,'joinRequests/ride_student'),{...submission(),status:'REJECTED',closedReason:'RIDE_FULL',createdAt:new Date(),updatedAt:new Date()}));
 await join(); await openSeat();
 const student=dbFor('student'),batch=writeBatch(student);
 batch.set(doc(student,'joinRequests/ride_student'),submission('student','PENDING'));
 batch.update(doc(student,'rideWaitlists/ride_student'),{status:'CANCELLED',updatedAt:serverTimestamp()});
 await assertSucceeds(batch.commit());
});

test('legacy join requests cannot contain waitlist statuses',async()=>{
 await assertFails(setDoc(doc(dbFor('student'),'joinRequests/ride_student'),submission()));
 await join();
 await assertFails(updateDoc(doc(dbFor('student'),'joinRequests/ride_student'),{status:'WAITLISTED'}));
});
test('an owner can withdraw their private waitlist after the ride is cancelled and unreadable',async()=>{
 await join();
 await admin(db=>updateDoc(doc(db,'rides/ride'),{activityStatus:'CANCELLED',capacityStatus:'NOT_APPLICABLE'}));
 await assertFails(getDoc(doc(dbFor('student'),'rides/ride')));
 await assertSucceeds(updateDoc(doc(dbFor('student'),'rideWaitlists/ride_student'),{status:'CANCELLED',updatedAt:serverTimestamp()}));
});
