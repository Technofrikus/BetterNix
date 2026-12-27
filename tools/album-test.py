#!/usr/bin/env python3
# Listet ein geteiltes iCloud-Album (Format ab iOS 27) und lädt die JPEGs, ohne Apple-Anmeldung.
# Aufruf: album-test.py <letzter Teil des Album-Links> <vorhandener Zielordner>
import sys,json,urllib.request,urllib.parse,datetime,hashlib,os,time
tok,out=sys.argv[1:3];C='com.apple.photos.cloud'
def req(u,p=None):
  r=urllib.request.Request(u,data=json.dumps(p).encode() if p else None,headers={'Content-Type':'text/plain','Origin':'https://www.icloud.com'} if p else {})
  try:
    with urllib.request.urlopen(r,timeout=30) as x:return x.status,dict(x.headers),x.read()
  except urllib.error.HTTPError as e:return e.code,dict(e.headers),e.read()
s,_,b=req(f'https://ckdatabasews.icloud.com/database/1/{C}/production/public/records/resolve?remapEnums=true',{'shortGUIDs':[{'value':tok}]})
r=json.loads(b)
if s!=200 or 'results' not in r: sys.exit(f'resolve {s} {b[:300]}')
r=r['results'][0];print('resolve',s,'keys',sorted(r));
if r.get('serverErrorCode'):sys.exit(r['serverErrorCode']+' '+r.get('reason',''))
a=r.get('anonymousPublicAccess')
if not a:sys.exit('kein anonymer Zugriff')
print('partition',a['databasePartition'],'access-keys',sorted(a),'title set',bool(r['share']['fields'].get('cloudkit.title')))
assert urllib.parse.urlparse(a['databasePartition']).hostname.endswith('.icloud.com')
recs=[];m=None
while True:
  p={'query':{'recordType':'CPLAssetAndMasterByAssetDateWithoutHiddenOrDeleted','filterBy':[{'fieldName':'direction','comparator':'EQUALS','fieldValue':{'value':'ASCENDING','type':'STRING'}}]},'zoneID':r['zoneID'],'resultsLimit':200}
  if m:p['continuationMarker']=m
  s,_,b=req(a['databasePartition'].rstrip('/')+f'/database/1/{C}/production/shared/records/query?'+urllib.parse.urlencode({'remapEnums':'true','publicAccessAuthToken':a['token']}),p)
  if s!=200:sys.exit(f'query {s} {b[:300]}')
  d=json.loads(b);recs+=d['records'];m=d.get('continuationMarker')
  if not m or not d['records']:break
M={x['recordName']:x['fields'] for x in recs if x['recordType']=='CPLMaster'};A=[x for x in recs if x['recordType']=='CPLAsset']
print('records',len(recs),'assets',len(A),'masters',len(M))
v=lambda f,k:f.get(k,{}).get('value')
ts=lambda x:datetime.datetime.fromtimestamp(x/1000).strftime('%Y-%m-%d %H:%M') if x else None
for i,x in enumerate(A,1):
  f=x['fields'];ma=M[v(f,'masterRef')['recordName']];src=f if any(k.startswith('res') and k.endswith('Res') for k in f) else ma
  print(f'\n#{i} aufgenommen {ts(v(f,"assetDate"))} hinzugefügt {ts(v(f,"addedDate"))} dauer {v(f,"duration")} orient {v(ma,"originalOrientation")} bearbeitet {src is f}')
  if i==1:print(' asset-felder',sorted(f))
  best=None
  for n in('JPEGThumb','JPEGMed','JPEGLarge','JPEGFull','Original'):
    z=v(src,f'res{n}Res')
    if not z:continue
    ty=v(src,f'res{n}FileType');w,h=v(src,f'res{n}Width'),v(src,f'res{n}Height');print('  ',n,ty,w,h,z['size'])
    if ty=='public.jpeg' and n!='JPEGThumb' and (best is None or (best[1]<1920 and max(w,h)>best[1])):best=(n,max(w,h),z)
  if not best:print('   KEIN JPEG');continue
  u=best[2]['downloadURL'].replace('${f}','photo.jpg');h=urllib.parse.urlparse(u).hostname
  assert h.endswith('.icloud-content.com') or h.endswith('.icloud.com'),h
  e=urllib.parse.parse_qs(urllib.parse.urlparse(u).query).get('e')
  s,hd,b=req(u);open(f'{out}/{i:02d}.jpg','wb').write(b)
  print('   geladen',best[0],s,hd.get('Content-Type'),len(b),b[:3].hex(),'gültig noch s',int(e[0])-int(time.time()) if e else None)
