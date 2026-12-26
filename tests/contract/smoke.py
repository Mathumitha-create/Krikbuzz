#!/usr/bin/env python3
"""Mandatory API smoke check. Run against an isolated demo database."""
import json,urllib.request,urllib.error,uuid,os
BASE=os.getenv('BASE_URL','http://localhost:8080')
def request(path,body=None,token=None):
 data=None if body is None else json.dumps(body).encode();headers={'Content-Type':'application/json'}
 if token:headers['Authorization']='Bearer '+token
 try:
  with urllib.request.urlopen(urllib.request.Request(BASE+path,data=data,headers=headers)) as r:return r.status,json.load(r)
 except urllib.error.HTTPError as e:return e.code,json.load(e)
def expect(path,body,status,token=None):
 code,res=request(path,body,token);assert code==status,(path,code,res);print(code,path);return res
assert expect('/api/health',None,200)=={'status':'ok'}
email=f'contract-{uuid.uuid4()}@example.com';body={'name':'Contract Fan','email':email,'password':'SecurePassword123!'}
auth=expect('/api/auth/signup',body,200);assert auth['user']['role']=='FAN';token=auth['token'];expect('/api/auth/login',{'email':email,'password':body['password']},200);expect('/api/auth/signup',body,409)
expect('/api/matches',None,200);match=expect('/api/matches/demo',None,200);balls=expect('/api/matches/demo/balls?since=0',None,200)['balls'];assert all(a['seq']<b['seq'] for a,b in zip(balls,balls[1:]))
i=match['state']['innings'][-1];over=i['legal']//6+1+(1 if i['started'] else 0)
if over<=20 and not i['complete']:
 p={'innings':i['number'],'over':over,'bucket':'6-10'};expect('/api/matches/demo/predictions',p,200,token);expect('/api/matches/demo/predictions',p,409,token)
expect('/api/matches/demo/leaderboard',None,200);expect('/api/matches/demo/chat',{'text':'you idiot'},422,token);expect('/api/matches/demo/ask',{'question':'Who is the top scorer?'},200,token);expect('/api/matches/demo/simulate',{},401);expect('/api/matches/demo/simulate',{},403,token)
print('Contract smoke passed; approved chat and Gemini require configured credentials.')
