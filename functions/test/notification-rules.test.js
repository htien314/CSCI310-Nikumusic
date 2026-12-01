'use strict';
const {test,before,after,beforeEach}=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
if(!process.env.FIRESTORE_EMULATOR_HOST) {
 test('Notification rules require the isolated Firestore emulator',{skip:true},()=>{});
} else {
 const {initializeTestEnvironment,assertSucceeds,assertFails}=require('@firebase/rules-unit-testing');
 const {doc,setDoc,getDoc,getDocs,updateDoc,deleteDoc,collection,query,where,writeBatch,serverTimestamp,Timestamp}=require('firebase/firestore');
 const project='demo-trojan-notifications';
 let env;
 const date=Timestamp.fromMillis(Date.now()+86400000);
 const later=Timestamp.fromMillis(date.toMillis()+1800000);
 const person=uid=>({userId:uid,displayName:uid,acceptedAt:Timestamp.fromMillis(1)});
 const ride={title:'Leavey to LAX',organizerId:'owner',participants:[person('owner')],participantIds:['owner'],
  maxRiders:3,activityStatus:'ON_TIME',capacityStatus:'OPEN',departureTime:date,delayedDepartureTime:null};
 const pending={rideId:'ride',userId:'alice',displayName:'alice',message:'Leavey pickup',status:'PENDING',
  createdAt:Timestamp.fromMillis(1),updatedAt:Timestamp.fromMillis(1)};
 const client=uid=>env.authenticatedContext(uid,{email:`${uid}@usc.edu`}).firestore();
 const alert=(type,recipient,actor='owner',extra={})=>({type,recipientId:recipient,actorId:actor,rideId:'ride',
  rideTitle:'Leavey to LAX',requestId:null,closedReason:null,departureTime:date,createdAt:serverTimestamp(),read:false,...extra});
 async function seed(path,data){await env.withSecurityRulesDisabled(ctx=>setDoc(doc(ctx.firestore(),path),data));}
 async function check(path){let snapshot; await env.withSecurityRulesDisabled(async ctx=>{snapshot=await getDoc(doc(ctx.firestore(),path));}); return snapshot;}
 before(async()=>{env=await initializeTestEnvironment({projectId:project,firestore:{rules:fs.readFileSync('../firestore.rules','utf8')}});});
 after(async()=>env.cleanup());
 beforeEach(async()=>{
  await env.clearFirestore(); await seed('rides/ride',ride); await seed('users/alice',{nickname:'alice'});
 });
 test('request and organizer alert are committed together',async()=>{
  const db=client('alice'),b=writeBatch(db);
  b.set(doc(db,'joinRequests/ride_alice'),{...pending,createdAt:serverTimestamp(),updatedAt:serverTimestamp()});
  b.set(doc(db,'notifications/join'),alert('JOIN_REQUEST','owner','alice',{requestId:'ride_alice'}));
  await assertSucceeds(b.commit());
  assert.equal((await check('joinRequests/ride_alice')).get('status'),'PENDING');
  assert.equal((await check('notifications/join')).get('read'),false);
  assert.deepEqual((await check('rides/ride')).get('participantIds'),['owner']);
 });
 test('organizer approval commits membership, request and requester alert',async()=>{
  await seed('joinRequests/ride_alice',pending);
  const db=client('owner'),b=writeBatch(db);
  b.update(doc(db,'rides/ride'),{participants:[person('owner'),person('alice')],participantIds:['owner','alice'],capacityStatus:'OPEN'});
  b.update(doc(db,'joinRequests/ride_alice'),{status:'ACCEPTED',updatedAt:serverTimestamp()});
  b.set(doc(db,'notifications/approved'),alert('REQUEST_ACCEPTED','alice','owner',{requestId:'ride_alice'}));
  await assertSucceeds(b.commit());
  assert.equal((await check('notifications/approved')).get('type'),'REQUEST_ACCEPTED');
 });
 test('rejection leaves seats unchanged and preserves its reason',async()=>{
  await seed('joinRequests/ride_alice',pending);
  const db=client('owner'),b=writeBatch(db);
  b.update(doc(db,'joinRequests/ride_alice'),{status:'REJECTED',closedReason:'RIDE_FULL',updatedAt:serverTimestamp()});
  b.set(doc(db,'notifications/rejected'),alert('REQUEST_REJECTED','alice','owner',{requestId:'ride_alice',closedReason:'RIDE_FULL'}));
  await assertSucceeds(b.commit()); assert.deepEqual((await check('rides/ride')).get('participantIds'),['owner']);
 });
 test('delay and new time are persisted in the member alert',async()=>{
  await seed('rides/ride',{...ride,participants:[person('owner'),person('alice')],participantIds:['owner','alice']});
  const db=client('owner'),b=writeBatch(db);
  b.update(doc(db,'rides/ride'),{activityStatus:'DELAYED',delayedDepartureTime:later});
  b.set(doc(db,'notifications/delayed'),alert('RIDE_DELAYED','alice','owner',{departureTime:later}));
  await assertSucceeds(b.commit()); assert.equal((await check('notifications/delayed')).get('departureTime').toMillis(),later.toMillis());
 });
 test('returning on time and cancellation both generate valid member events',async()=>{
  await seed('rides/ride',{...ride,activityStatus:'DELAYED',delayedDepartureTime:later,participants:[person('owner'),person('alice')],participantIds:['owner','alice']});
  const db=client('owner'),b=writeBatch(db);
  b.update(doc(db,'rides/ride'),{activityStatus:'ON_TIME',delayedDepartureTime:null});
  b.set(doc(db,'notifications/on-time'),alert('RIDE_ON_TIME','alice'));
  await assertSucceeds(b.commit());
  const c=writeBatch(db);
  c.update(doc(db,'rides/ride'),{activityStatus:'CANCELLED',capacityStatus:'NOT_APPLICABLE'});
  c.set(doc(db,'notifications/cancelled'),alert('RIDE_CANCELLED','alice'));
  await assertSucceeds(c.commit());
 });
 test('recipient can read only their scoped inbox and persist the read flag',async()=>{
  await seed('notifications/a',{...alert('RIDE_CANCELLED','alice'),createdAt:Timestamp.now()});
  const alice=client('alice'),bob=client('bob');
  await assertSucceeds(getDocs(query(collection(alice,'notifications'),where('recipientId','==','alice'))));
  await assertFails(getDocs(collection(alice,'notifications')));
  await assertFails(getDoc(doc(bob,'notifications/a')));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(),'notifications/a')));
  await assertSucceeds(updateDoc(doc(alice,'notifications/a'),{read:true}));
  assert.equal((await getDoc(doc(client('alice'),'notifications/a'))).get('read'),true);
 });
 test('recipient cannot alter event content, reset read or delete it',async()=>{
  await seed('notifications/a',{...alert('RIDE_CANCELLED','alice'),createdAt:Timestamp.now()});
  const db=client('alice');
  for(const change of [{rideTitle:'Forged'},{recipientId:'bob'},{type:'REQUEST_ACCEPTED'},{createdAt:Timestamp.now()}])
   await assertFails(updateDoc(doc(db,'notifications/a'),change));
  await assertSucceeds(updateDoc(doc(db,'notifications/a'),{read:true}));
  await assertFails(updateDoc(doc(db,'notifications/a'),{read:false}));
  await assertFails(deleteDoc(doc(db,'notifications/a')));
  await assertFails(updateDoc(doc(client('owner'),'notifications/a'),{read:true}));
 });
 test('fake or replayed events without a source transition are refused',async()=>{
  await seed('rides/ride',{...ride,participantIds:['owner','alice'],participants:[person('owner'),person('alice')]});
  const db=client('owner');
  await assertFails(setDoc(doc(db,'notifications/fake'),alert('RIDE_DELAYED','alice','owner',{departureTime:later})));
  await seed('joinRequests/ride_alice',{...pending,status:'ACCEPTED'});
  await assertFails(setDoc(doc(db,'notifications/replay'),alert('REQUEST_ACCEPTED','alice','owner',{requestId:'ride_alice'})));
 });
 test('wrong recipient, actor, time or title rolls back the entire action',async()=>{
  await seed('rides/ride',{...ride,participantIds:['owner','alice'],participants:[person('owner'),person('alice')]});
  for(const extra of [{recipientId:'stranger'},{actorId:'alice'},{departureTime:date},{rideTitle:'Wrong'},{createdAt:Timestamp.fromMillis(1)}]) {
   const db=client('owner'),b=writeBatch(db);
   b.update(doc(db,'rides/ride'),{activityStatus:'DELAYED',delayedDepartureTime:later});
   b.set(doc(db,'notifications/invalid'),alert('RIDE_DELAYED','alice','owner',{departureTime:later,...extra}));
   await assertFails(b.commit()); assert.equal((await check('rides/ride')).get('activityStatus'),'ON_TIME');
   assert.equal((await check('notifications/invalid')).exists(),false);
  }
 });
 test('six-person cancellation delivers all five member alerts within rule limits',async()=>{
  const ids=['owner','alice','bob','carol','dan','eve'];
  await seed('rides/ride',{...ride,maxRiders:6,capacityStatus:'FULL',participants:ids.map(person),participantIds:ids});
  const db=client('owner'),b=writeBatch(db);
  b.update(doc(db,'rides/ride'),{activityStatus:'CANCELLED',capacityStatus:'NOT_APPLICABLE'});
  for(const uid of ids.slice(1)) b.set(doc(db,'notifications/cancel-'+uid),alert('RIDE_CANCELLED',uid));
  await assertSucceeds(b.commit());
  for(const uid of ids.slice(1)) assert.equal((await check('notifications/cancel-'+uid)).get('recipientId'),uid);
 });
 test('one-seat approval alerts the accepted rider and the automatically rejected requester',async()=>{
  await seed('rides/ride',{...ride,maxRiders:2});
  await seed('joinRequests/ride_alice',pending);
  await seed('joinRequests/ride_bob',{...pending,userId:'bob',displayName:'bob'});
  const db=client('owner'),b=writeBatch(db);
  b.update(doc(db,'rides/ride'),{participants:[person('owner'),person('alice')],participantIds:['owner','alice'],capacityStatus:'FULL'});
  b.update(doc(db,'joinRequests/ride_alice'),{status:'ACCEPTED',updatedAt:serverTimestamp()});
  b.update(doc(db,'joinRequests/ride_bob'),{status:'REJECTED',closedReason:'RIDE_FULL',updatedAt:serverTimestamp()});
  b.set(doc(db,'notifications/yes'),alert('REQUEST_ACCEPTED','alice','owner',{requestId:'ride_alice'}));
  b.set(doc(db,'notifications/no'),alert('REQUEST_REJECTED','bob','owner',{requestId:'ride_bob',closedReason:'RIDE_FULL'}));
  await assertSucceeds(b.commit());
  assert.equal((await check('notifications/no')).get('closedReason'),'RIDE_FULL');
 });
 test('unauthorized ride changes create no alert',async()=>{
  const db=client('alice'),b=writeBatch(db);
  b.update(doc(db,'rides/ride'),{activityStatus:'CANCELLED',capacityStatus:'NOT_APPLICABLE'});
  b.set(doc(db,'notifications/bad'),alert('RIDE_CANCELLED','owner','alice'));
  await assertFails(b.commit()); assert.equal((await check('notifications/bad')).exists(),false);
 });
}
