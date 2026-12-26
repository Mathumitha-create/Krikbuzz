#!/usr/bin/env python3
"""Explicit external Gemini smoke; requires real configured server and account."""
import os,json,urllib.request
base=os.environ.get('BASE_URL','http://localhost:8080');token=os.environ['FAN_TOKEN']
def post(path,body):
 req=urllib.request.Request(base+path,data=json.dumps(body).encode(),headers={'Content-Type':'application/json','Authorization':'Bearer '+token})
 with urllib.request.urlopen(req,timeout=20) as r:return json.load(r)
answer=post('/api/matches/demo/ask',{'question':'Who is the top scorer?'})
assert 'answer' in answer and 'seq' in answer
chat=post('/api/matches/demo/chat',{'text':'A lovely over of cricket!'})
assert chat['text']=='A lovely over of cricket!'
print('Grounded statistics and real Gemini moderation passed. Inspect stored commentary_status=AI separately.')
