"""List Chinese text fragments in the Android sources that assets/i18n/th.json does not translate yet.
Usage: python3 android/tools/thai_missing.py
"""
import os,re,json,sys
cj=re.compile('[一-鿿]')
def unesc(s):
    try: return json.loads('"'+s.replace('\\$','$').replace("\\'","'")+'"')
    except Exception: return s
def lex(t,kotlin,out,i=0,stop=None):
    n=len(t)
    while i<n:
        c=t[i]
        if stop and c=='}' : return i+1
        if stop and c=='{':
            i=lex(t,kotlin,out,i+1,stop=True); continue
        if t.startswith('//',i): j=t.find('\n',i); i=n if j<0 else j; continue
        if t.startswith('/*',i): j=t.find('*/',i+2); i=n if j<0 else j+2; continue
        if c=="'":
            j=i+1
            while j<n and t[j]!="'":
                j+=2 if t[j]=='\\' else 1
            i=j+1; continue
        if c=='"':
            raw=kotlin and t.startswith('"""',i)
            i=i+3 if raw else i+1
            seg=''
            while i<n:
                if raw and t.startswith('"""',i):
                    while i+3<n and t[i+3]=='"': seg+='"'; i+=1
                    i+=3; break
                if not raw and t[i]=='"': i+=1; break
                if not raw and t[i]=='\\': seg+=t[i:i+2]; i+=2; continue
                if kotlin and t[i]=='$' and i+1<n and t[i+1]=='{':
                    out.append(seg); seg=''
                    i=lex(t,kotlin,out,i+2,stop=True); continue
                if kotlin and t[i]=='$' and i+1<n and (t[i+1].isalpha() or t[i+1]=='_'):
                    out.append(seg); seg=''; i+=1
                    while i<n and (t[i].isalnum() or t[i]=='_'): i+=1
                    continue
                seg+=t[i]; i+=1
            out.append(seg); continue
        i+=1
    return i
here=os.path.dirname(os.path.abspath(__file__))
src=os.path.join(here,'..','app','src','main','java')
known=json.load(open(os.path.join(here,'..','app','src','main','assets','i18n','th.json'),encoding='utf-8'))
missing={}
for r,_,fs in os.walk(src):
  for f in fs:
    if not f.endswith(('.kt','.java')): continue
    t=open(os.path.join(r,f),encoding='utf-8').read(); out=[]
    lex(t,f.endswith('.kt'),out)
    for s in map(unesc,out):
        if cj.search(s) and s not in known and len(s)<300: missing.setdefault(s,f)
for s,f in missing.items(): print(f'{f}\t{s!r}')
print(len(missing),'untranslated fragments',file=sys.stderr)
