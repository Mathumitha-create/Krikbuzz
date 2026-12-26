#!/usr/bin/env python3
"""Generate private local development credentials. Never overwrites an existing .env."""
from pathlib import Path
import secrets,os
root=Path(__file__).resolve().parents[1];target=root/'.env'
if target.exists():
 print('.env already exists; no changes made.');raise SystemExit(0)
password=secrets.token_urlsafe(24);text=(root/'.env.example').read_text()
values={'POSTGRES_PASSWORD':password,'DATABASE_PASSWORD':password,'JWT_SECRET':secrets.token_urlsafe(48),'ADMIN_EMAIL':'admin@krikbuzz.local','ADMIN_PASSWORD':secrets.token_urlsafe(24)+'Aa1!'}
lines=[]
for line in text.splitlines():
 key=line.partition('=')[0]
 lines.append(key+'='+values[key] if key in values else line)
fd=os.open(target,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600)
with os.fdopen(fd,'w') as f:f.write('\n'.join(lines)+'\n')
print('Created private .env with local database, JWT and administrator credentials. Configure Gemini and VAPID separately.')
