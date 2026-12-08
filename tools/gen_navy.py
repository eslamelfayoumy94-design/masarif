# Builds the navy recolor rules: every base CSS declaration that uses a purple/indigo hex gets a
# copy scoped to html[data-ui=navy] with the hex swapped for its navy counterpart.
import re,sys
p='/home/claude/app/index.html';s=open(p).read()
START='/* NAVYGEN:start */';END='/* NAVYGEN:end */'
if START in s:
    a=s.index(START);b=s.index(END)+len(END)+1;s=s[:a]+s[b:]
M={}
for h in '37318E 4338CA 4037B5 312E81 3730A3 6D28D9 2A2F8A 4F46E5 26236B'.split():M[h]='#1B2A63'
for h in '6254E8 5B4BD6 7C3AED 6366F1 8B5CF6'.split():M[h]='#2E438F'
M['7565EA']='#4A5FA8'
for h in 'EEF0FF ECEBFF F1EEFF E8E7FB E0E7FF EEF2FF EDE9FE DDD6FE'.split():M[h]='#E6EAF4'
for h in 'DCDDFB C7D2FE'.split():M[h]='#CBD3EA'
for h in '7C73F0 A5B4FC A5A0FF C4B5FD C7C2FF A78BFA'.split():M[h]='#9FB0EA'
for h in '25244A 2A2850 2B2148 2A2860'.split():M[h]='#1E2848'
M['33367A']='#2A3766'
for h in '1E1B4B 2B1F4A 1F2040 2E1065 34306B 3B3870'.split():M[h]='#1E2848'
for h in '4C1D95 5B21B6 3B3FB5'.split():M[h]='#1B2A63'
M['3B3F8F']='#2A3766'
for h in 'F3ECFD F1ECFE E4E2FB ECE6F7'.split():M[h]='#E6EAF4'
M['C7C8F5']='#CBD3EA'
for h in '7C6CF2 9D90FF'.split():M[h]='#9FB0EA'
RE=re.compile(r'#('+'|'.join(M)+r')(?![0-9A-Fa-f])',re.I)
def pre(sel):
    out=[]
    for part in sel.split(','):
        q=part.strip()
        if not q:continue
        if 'data-ui=' in q:return None
        if q.startswith(':root'):q='html[data-ui=navy]'+q[5:]
        elif q.startswith('html'):q='html[data-ui=navy]'+q[4:]
        else:q='html[data-ui=navy] '+q
        out.append(q)
    return ','.join(out)
def walk(css):
    out=[];i=0;n=len(css)
    while i<n:
        j=css.find('{',i)
        if j<0:break
        head=css[i:j].strip();head=re.sub(r'/\*.*?\*/','',head,flags=re.S).strip()
        # find matching brace
        d=0;k=j
        while k<n:
            if css[k]=='{':d+=1
            elif css[k]=='}':
                d-=1
                if d==0:break
            k+=1
        body=css[j+1:k];i=k+1
        if head.startswith('@media') or head.startswith('@supports'):
            inner=walk(body)
            if inner:out.append(head+'{'+inner+'}')
            continue
        if head.startswith('@'):continue
        if 'NAVY' in head:continue
        decls=[d.strip() for d in body.split(';') if d.strip()]
        hit=[RE.sub(lambda m:M[m.group(1).upper()],d) for d in decls if RE.search(d)]
        if not hit:continue
        sel=pre(head)
        if sel:out.append(sel+'{'+';'.join(hit)+'}')
    return '\n'.join(out)
gen=[]
for m in re.finditer(r'<style[^>]*>(.*?)</style>',s,re.S):
    g=walk(m.group(1))
    if g:gen.append(g)
G=START+'\n'+'\n'.join(gen)+'\n'+END+'\n'
k='/* NAVY accents:'
assert s.count(k)==1
s=s.replace(k,G+k)
open(p,'w').write(s)
print(len(G),G.count('{'))
