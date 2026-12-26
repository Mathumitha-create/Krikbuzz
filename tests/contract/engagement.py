#!/usr/bin/env python3
"""Checks real Redis limits and settled predictions against an isolated running stack."""
import json,os,urllib.request,urllib.error,uuid,time
bases=os.getenv('BASE_URLS','http://localhost:8080').split(',')
def call(path,body=None,token=None,base=None):
 req=urllib.request.Request((base or bases[0])+path,data=None if body is None else json.dumps(body).encode(),headers={'Content-Type':'application/json',**({'Authorization':'Bearer '+token} if token else {})})
 try:
  with urllib.request.urlopen(req,timeout=15) as r:return r.status,json.load(r)
 except urllib.error.HTTPError as e:return e.code,json.load(e)
email='engagement-'+str(uuid.uuid4())+'@example.com';code,fan=call('/api/auth/signup',{'name':'Engagement Fan','email':email,'password':'SecurePassword123!'});assert code==200;token=fan['token']
statuses=[call('/api/matches/demo/chat',{'text':'you idiot'},token,bases[n%len(bases)])[0] for n in range(6)];assert statuses==[422]*5+[429],statuses
print('Distributed Redis rate limit:',statuses)
admin_email=os.environ.get('ADMIN_EMAIL');admin_password=os.environ.get('ADMIN_PASSWORD')
if admin_email and admin_password:
 code,admin=call('/api/auth/login',{'email':admin_email,'password':admin_password});assert code==200;at=admin['token'];assert call('/api/admin/status',token=at)[0]==200
 # Choose the only valid upcoming over using an authoritative snapshot.
 _,m=call('/api/matches/demo');s=m['state'];i=s['innings'][-1]
 if i['complete'] or i['legal']//6+1+(1 if i['started'] else 0)>20:
  call('/api/matches/demo/simulate',{},at);_,m=call('/api/matches/demo');s=m['state'];i=s['innings'][-1]
 target=i['legal']//6+1+(1 if i['started'] else 0);innings=i['number'];cycle=s['cycleId'];p={'innings':innings,'over':target,'bucket':'6-10'}
 assert call('/api/matches/demo/predictions',p,token)[0]==200
 assert call('/api/matches/demo/predictions',p,token)[0]==409
 settled=None
 for n in range(25):
  assert call('/api/matches/demo/simulate',{},at)[0]==200
  code,history=call('/api/matches/demo/predictions/me',token=token);settled=next(x for x in history if x['match_cycle_id']==cycle and x['over_number']==target and x['innings_number']==innings)
  if settled['status']=='SETTLED':break
 assert settled['status']=='SETTLED',settled
 runs=settled['actual_runs'];expected=10 if 6<=runs<=10 else 3
 assert settled['points']==expected,settled
 # A new account cannot submit for the completed over.
 code,other=call('/api/auth/signup',{'name':'Lock Check','email':'lock-'+str(uuid.uuid4())+'@example.com','password':'SecurePassword123!'})
 assert code==200
 assert call('/api/matches/demo/predictions',p,other['token'])[0]==409
 print('Prediction settled correctly:',json.dumps({k:settled[k] for k in ['over_number','actual_runs','points','status']}))
 code,leaderboard=call('/api/matches/demo/leaderboard');assert code==200 and any(x['id']==fan['user']['id'] for x in leaderboard)
 print('Admin authorization, server locking, unique prediction, settlement and leaderboard passed.')
