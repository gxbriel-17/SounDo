#!/usr/bin/env python3
"""Local-only quality gates. Python 3.10+, standard library. Never invokes adb."""
import argparse, collections, hashlib, json, math, os, re, shutil, struct, subprocess, sys, zipfile
from pathlib import Path
from xml.etree import ElementTree as ET

PASS, FAIL, UNKNOWN, NA = 'PASS', 'FAIL', 'NOT MEASURED', 'N/A'
A = '{http://schemas.android.com/apk/res/android}'
def read(p): return json.loads(Path(p).read_text(encoding='utf-8-sig'))
def sha(p):
    h=hashlib.sha256()
    with open(p,'rb') as f:
        for b in iter(lambda:f.read(1048576),b''): h.update(b)
    return h.hexdigest()
def finding(check,status,detail,required=True): return dict(check=check,status=status,detail=detail,required=required)
def report(findings,**extra):
    return dict(schema=4,gate='FAIL' if any(f['required'] and f['status']==FAIL for f in findings) else 'NOT MEASURED' if any(f['required'] and f['status']!=PASS for f in findings) else 'PASS',findings=findings,**extra)
def emit(data,out=None):
    s=json.dumps(data,ensure_ascii=False,indent=2,allow_nan=False)
    if out: Path(out).parent.mkdir(parents=True,exist_ok=True); Path(out).write_text(s+'\n',encoding='utf-8')
    print(s)
    return {'PASS':0,'FAIL':1,'NOT MEASURED':2}.get(data.get('gate'),0)
def sdk_tool(name):
    exts=['.exe','.bat',''] if os.name=='nt' else ['']
    for e in exts:
        p=shutil.which(name+e)
        if p:return p
    for root in filter(None,[os.getenv('ANDROID_SDK_ROOT'),os.getenv('ANDROID_HOME')]):
        root=Path(root)
        dirs=[root/'cmdline-tools/latest/bin',*sorted((root/'build-tools').glob('*'),key=lambda p:tuple(map(int,re.findall(r'\d+',p.name))),reverse=True),*sorted((root/'cmdline-tools').glob('*/bin'),reverse=True)]
        for d in dirs:
            for e in exts:
                p=d/(name+e)
                if p.is_file():return str(p)
    return None
def run_tool(name,args):
    p=sdk_tool(name)
    if not p:return None,'SDK tool missing: '+name
    try:
        r=subprocess.run([p,*map(str,args)],capture_output=True,text=True,errors='replace',timeout=120)
        return r.returncode,r.stdout+'\n'+r.stderr
    except (OSError,subprocess.TimeoutExpired) as e:return None,str(e)
def category(n):
    n=n.removeprefix('base/')
    if n.endswith('.dex'):return 'dex'
    if n.startswith('lib/'):return 'native'
    if n.startswith('assets/'):return 'assets'
    if n.startswith('res/') or n in ('resources.arsc','resources.pb'):return 'resources'
    if n.startswith(('META-INF/','BUNDLE-METADATA/')):return 'metadata'
    return 'other'
def analyze(path,hash_entries=False,top=20):
    with zipfile.ZipFile(path) as z:
        entries=[i for i in z.infolist() if not i.is_dir()]; counts=collections.Counter(i.filename for i in entries); cats={}; hashes=collections.defaultdict(list)
        for i in entries:
            c=cats.setdefault(category(i.filename),dict(entries=0,compressed_bytes=0,uncompressed_bytes=0));c['entries']+=1;c['compressed_bytes']+=i.compress_size;c['uncompressed_bytes']+=i.file_size
            if hash_entries:
                h=hashlib.sha256()
                with z.open(i) as f:
                    for b in iter(lambda:f.read(1048576),b''):h.update(b)
                hashes[h.hexdigest()].append(i.filename)
        return dict(path=str(path),file_bytes=Path(path).stat().st_size,sha256=sha(path),categories=cats,entry_count=len(entries),duplicate_paths=[n for n,c in counts.items() if c>1],identical_content_groups=[v for v in hashes.values() if len(v)>1],largest_entries=[dict(path=i.filename,compressed_bytes=i.compress_size,uncompressed_bytes=i.file_size) for i in sorted(entries,key=lambda i:i.compress_size,reverse=True)[:top]],native_entries=[i.filename for i in entries if i.filename.endswith('.so')],profile_entries=[i.filename for i in entries if i.filename.endswith(('baseline.prof','baseline.profm')) and i.file_size>0])
def inspect_xml(xml,expected=None):
    root=ET.fromstring(xml);app=root.find('application')
    if root.tag!='manifest' or app is None:raise ValueError('Not a merged application manifest')
    pkg=root.get('package'); findings=[]
    for key in ('debuggable','testOnly'):
        val=app.get(A+key,'false'); findings.append(finding(key,PASS if val=='false' else FAIL if val=='true' else UNKNOWN,val))
    if not pkg:findings.append(finding('package_present',FAIL,'Manifest package missing'))
    if expected:findings.append(finding('package',PASS if pkg==expected else FAIL,dict(actual=pkg,expected=expected)))
    comps=[dict(type=c.tag,name=c.get(A+'name'),exported=c.get(A+'exported'),permission=c.get(A+'permission'),intent_filter=c.find('intent-filter') is not None) for c in app if c.tag in ('activity','activity-alias','service','receiver','provider')]
    sdk=root.find('uses-sdk'); return report(findings,package=pkg,version_code=root.get(A+'versionCode'),version_name=root.get(A+'versionName'),min_sdk=sdk.get(A+'minSdkVersion') if sdk is not None else None,target_sdk=sdk.get(A+'targetSdkVersion') if sdk is not None else None,permissions=[c.get(A+'name') for c in root if c.tag.startswith('uses-permission')],components=comps,security_flags={k:app.get(A+k) for k in ('allowBackup','usesCleartextTraffic','networkSecurityConfig')},review_required='Exports, permissions, backup and implicit defaults require manual review.')
def inspect_apk(path,expected=None):
    rc,s=run_tool('apkanalyzer',['manifest','print',str(Path(path).resolve())]);
    if rc!=0:return report([finding('manifest',UNKNOWN if rc is None else FAIL,s)])
    return inspect_xml(s.strip(),expected)
def profiles(path,required=True):
    a=analyze(path); paths=[p for p in a['profile_entries'] if p in ('assets/dexopt/baseline.prof','BUNDLE-METADATA/com.android.tools.build.profiles/baseline.prof')]
    return report([finding('baseline_profile_packaged',PASS if paths else FAIL if required else UNKNOWN,paths,required)],note='Presence only, not profile installation or effectiveness.')
def compare(before,after,limit=None):
    a,b=analyze(before),analyze(after); d=b['file_bytes']-a['file_bytes']; return report([finding('apk_growth',UNKNOWN if limit is None else PASS if d<=limit else FAIL,dict(delta=d,budget=limit),limit is not None)],before_sha256=a['sha256'],after_sha256=b['sha256'],delta_bytes=d,category_delta_compressed_bytes={k:b['categories'].get(k,{}).get('compressed_bytes',0)-a['categories'].get(k,{}).get('compressed_bytes',0) for k in sorted(a['categories'].keys()|b['categories'].keys())},note='Compare equivalent variants only; archive size is not download size.')
def elf_check(path):
    results=[]
    with zipfile.ZipFile(path) as z:
        for i in z.infolist():
            if not i.filename.endswith('.so') or not i.filename.startswith('lib/'):continue
            # Bound memory and validate program-header bounds.
            if i.file_size>256*1024*1024:results.append((i.filename,UNKNOWN,'oversized ELF'));continue
            b=z.read(i); status=PASS; reason='PT_LOAD alignment >= 16 KiB and congruent offsets'
            try:
                if b[:4]!=b'\x7fELF' or b[4] not in (1,2) or b[5] not in (1,2):raise ValueError('invalid ELF')
                e='<' if b[5]==1 else '>'; is64=b[4]==2
                h=struct.unpack_from(e+('HHIQQQIHHHHHH' if is64 else 'HHIIIIIHHHHHH'),b,16); off,ents,num=h[4],h[8],h[9]; fmt=e+('IIQQQQQQ' if is64 else 'IIIIIIII'); seen=0
                if ents<struct.calcsize(fmt) or off+ents*num>len(b):raise ValueError('invalid program header table')
                for n in range(num):
                    p=struct.unpack_from(fmt,b,off+n*ents)
                    if p[0]!=1:continue
                    seen+=1; o,v,align=(p[2],p[3],p[7]) if is64 else (p[1],p[2],p[7])
                    if align<16384 or align&(align-1) or (v-o)%16384:status=FAIL;reason='PT_LOAD not 16 KiB aligned'
                if not seen:raise ValueError('no PT_LOAD segments')
            except (ValueError,IndexError,struct.error) as e:status=FAIL;reason=str(e)
            results.append((i.filename,status,reason))
    return finding('native_elf_alignment',FAIL if any(x[1]==FAIL for x in results) else UNKNOWN if any(x[1]==UNKNOWN for x in results) else PASS,results or 'No native libraries')
def verify(path,cfg,pr=False):
    if Path(path).suffix.lower()!='.apk':raise ValueError('APK only; AAB needs bundletool validate')
    a=analyze(path);fs=[finding('unique_zip_paths',PASS if not a['duplicate_paths'] else FAIL,a['duplicate_paths'])]; budget=cfg.get('max_apk_bytes');fs.append(finding('apk_budget',UNKNOWN if budget is None else PASS if a['file_bytes']<=budget else FAIL,dict(bytes=a['file_bytes'],budget=budget),budget is not None))
    m=inspect_apk(path,cfg.get('expected_package'));fs+=m['findings']; fs+=profiles(path,cfg.get('require_baseline_profile',True))['findings']
    if not cfg.get('expected_package'):fs.append(finding('expected_package_config',UNKNOWN,'Expected package not configured'))
    if pr:fs.append(finding('signature',NA,'Unsigned PR artifact allowed',False))
    else:
        rc,s=run_tool('apksigner',['verify','--verbose','--print-certs',str(Path(path).resolve())]);fs.append(finding('signature',UNKNOWN if rc is None else PASS if rc==0 else FAIL,s)); cert=cfg.get('expected_certificate_sha256'); actual=[v.replace(':','').lower() for v in re.findall(r'Signer #\d+ certificate SHA-256 digest:\s*([0-9a-fA-F:]+)',s)]; fs.append(finding('expected_certificate',UNKNOWN if not cert or rc is None else PASS if rc==0 and set(actual)=={cert.replace(':','').lower()} else FAIL,dict(expected=cert,actual=actual)))
    if cfg.get('require_16kb_zip_alignment',True):
        rc,s=run_tool('zipalign',['-c','-P','16','-v','4',str(Path(path).resolve())]);fs.append(finding('zip_alignment',UNKNOWN if rc is None else PASS if rc==0 else FAIL,s[-3000:]));fs.append(elf_check(path))
    return report(fs,artifact=a,manifest=m,mode='pr-static' if pr else 'final-apk-static-only',release_ready='NOT ASSESSED',manual_release_review='Runtime, store, security, R8, device updates and performance remain separate gates.')

def device_plan(apk,cfg,approval,serial):
    # Read-only preflight; an approval record is user-supplied evidence, not authentication.
    a=analyze(apk); m=inspect_apk(apk); target=m.get('package'); prod=cfg.get('expected_package'); allowed=cfg.get('allowed_test_packages',[]); task=cfg.get('benchmark_task'); safe_tasks=cfg.get('allowed_benchmark_tasks',[])
    require_approval=cfg.get('device_frozen') is True or cfg.get('require_device_approval') is True
    selected_serial=serial.strip() if isinstance(serial,str) else ''
    recorded_serial=approval.get('serial').strip() if isinstance(approval.get('serial'),str) else ''
    actual_hash=a['sha256'].lower(); approved_hash=approval.get('apk_sha256').strip().lower() if isinstance(approval.get('apk_sha256'),str) else ''
    approval_hash_ok=bool(approved_hash) and approved_hash==actual_hash
    approval_serial_ok=bool(selected_serial) and bool(recorded_serial) and selected_serial==recorded_serial
    owner_approved=approval.get('approved') is True
    fs=[finding('isolated_package',UNKNOWN if not target else PASS if prod and target!=prod and target in allowed else FAIL,dict(target=target,production=prod)),finding('explicit_device',PASS if selected_serial else FAIL,'Exact serial must be supplied for this run'),finding('benchmark_task',PASS if task and task in safe_tasks and 'release' not in task.lower() else FAIL,task)]
    if cfg.get('require_device_approval') is True and cfg.get('device_frozen') is not True:
        fs.append(finding('device_frozen_default',FAIL,'Approval-required project configs must remain frozen by default'))
    elif cfg.get('device_frozen') is True:
        fs.append(finding('device_frozen_default',PASS,'Config preserves the default device freeze'))
    if require_approval:
        fs.extend([finding('exact_apk',PASS if approval_hash_ok else FAIL,actual_hash),finding('approval_serial',PASS if approval_serial_ok else FAIL,'Selected serial must match the approval record'),finding('owner_approval',PASS if owner_approved else FAIL,'Explicit owner approval is required for this project config')])
    return report(fs,artifact_sha256=a['sha256'],package=target,task=task,execution='NONE: read-only advisory; no ADB invocation or OS enforcement.')

def performance(path,cfg,baseline=None):
    raw=read(path); old=read(baseline) if baseline else None; fs=[]; summaries={}; tests=raw.get('benchmarks',[]); policies=cfg.get('performance_budgets',{}); seen=set()
    # Comparison identity is external provenance, not inferred from metric names.
    context=raw.get('quality_context',{}); oldctx=old.get('quality_context',{}) if old else {}; identity=('device','refresh_hz','variant','fixture','compilation','scenario_version'); comparable=bool(old) and all(context.get(k) is not None and context.get(k)==oldctx.get(k) for k in identity)
    prior={x.get('name'):x for x in old.get('benchmarks',[])} if old else {}
    for t in tests:
        name=t.get('name','');
        if name in seen: raise ValueError('Duplicate benchmark: '+name)
        seen.add(name); metrics=t.get('metrics',{}); summaries[name]={}; policy=policies.get(name,{})
        for metric,rule in policy.items():
            v=metrics.get(metric,{}); field=rule.get('field','median'); value=v.get(field); runs=v.get('runs',[]); valid=isinstance(value,(int,float)) and not isinstance(value,bool) and math.isfinite(value) and (value>=0 or metric.startswith('frameOverrunMs')) and isinstance(runs,list) and len(runs)>=cfg.get('min_iterations',5) and all(isinstance(x,(int,float)) and not isinstance(x,bool) and math.isfinite(x) for x in runs)
            status=UNKNOWN if not valid else PASS if value<=rule['max'] else FAIL
            fs.append(finding(name+'/'+metric,status,dict(value=value,budget=rule['max'],field=field,iterations=len(runs) if isinstance(runs,list) else 0))); summaries[name][metric]=value
            if 'max_growth_percent' in rule:
                before=prior.get(name,{}).get('metrics',{}).get(metric,{}).get(field); ok=comparable and valid and isinstance(before,(int,float)) and before>0 and math.isfinite(before); delta=(value/before-1)*100 if ok else None
                fs.append(finding(name+'/'+metric+'/regression',UNKNOWN if delta is None else PASS if delta<=rule['max_growth_percent'] else FAIL,dict(delta_percent=delta,comparable=comparable)))
            if 'max_growth_absolute' in rule:
                before=prior.get(name,{}).get('metrics',{}).get(metric,{}).get(field); ok=comparable and valid and isinstance(before,(int,float)) and not isinstance(before,bool) and math.isfinite(before); delta=value-before if ok else None
                fs.append(finding(name+'/'+metric+'/absolute_regression',UNKNOWN if delta is None else PASS if delta<=rule['max_growth_absolute'] else FAIL,dict(delta=delta,comparable=comparable)))
    for n in policies.keys()-seen:fs.append(finding(n,UNKNOWN,'Required scenario missing'))
    if not policies or not any(policies.values()):fs.append(finding('performance_policy',UNKNOWN,'No configured budgets'))
    return report(fs,metrics=summaries,comparable=comparable,note='Reads aggregate Macrobenchmark metrics only; no inferred FPS or jank. Percentile metrics use exact exported metric names. Context must be supplied by runner.')

def evidence(path):
    d=read(path); fs=[]; commit=d.get('commit_sha',''); fs.append(finding('exact_commit',PASS if re.fullmatch(r'[0-9a-f]{40}',commit) else FAIL,commit));
    for check in d.get('required_checks',['build','unit_tests','lint','apk_static']):
        x=d.get('checks',{}).get(check,{}); status=x.get('status',UNKNOWN); p=x.get('artifact'); digest=x.get('sha256'); actual=sha(p) if p and Path(p).is_file() else None
        fs.append(finding(check,FAIL if status==FAIL else PASS if status==PASS and x.get('commit_sha')==commit and actual and digest==actual else UNKNOWN,'Evidence hash and commit must match; contents require review'))
    return report(fs,note='Provenance consistency only; not proof of truthful test results.')
def main(argv=None):
    p=argparse.ArgumentParser(description=__doc__); sub=p.add_subparsers(dest='cmd',required=True)
    for name in ('analyze','manifest','profiles','compare','verify','device-plan','performance','evidence'):
        q=sub.add_parser(name); q.add_argument('input'); q.add_argument('--out')
        if name=='analyze':q.add_argument('--hash-entries',action='store_true');q.add_argument('--top',type=int,default=20)
        if name=='manifest':q.add_argument('--xml',action='store_true');q.add_argument('--package')
        if name=='profiles':q.add_argument('--required',action='store_true')
        if name=='compare':q.add_argument('after');q.add_argument('--max-growth-bytes',type=int)
        if name in ('verify','device-plan','performance'):q.add_argument('--config',default='config/android-quality.json')
        if name=='verify':q.add_argument('--pr',action='store_true')
        if name=='device-plan':q.add_argument('--approval',help='Project-required local approval record JSON');q.add_argument('--serial',required=True)
        if name=='performance':q.add_argument('--baseline')
    a=p.parse_args(argv)
    try:
        if a.cmd=='analyze':r=analyze(a.input,a.hash_entries,a.top)
        elif a.cmd=='manifest':r=inspect_xml(Path(a.input).read_text(encoding='utf-8-sig'),a.package) if a.xml else inspect_apk(a.input,a.package)
        elif a.cmd=='profiles':r=profiles(a.input,a.required)
        elif a.cmd=='compare':r=compare(a.input,a.after,a.max_growth_bytes)
        elif a.cmd=='verify':r=verify(a.input,read(a.config),a.pr)
        elif a.cmd=='device-plan':r=device_plan(a.input,read(a.config),(read(a.approval) if a.approval else {}),a.serial)
        elif a.cmd=='performance':r=performance(a.input,read(a.config),a.baseline)
        else:r=evidence(a.input)
        r['module']=a.cmd; return emit(r,a.out)
    except (OSError,ValueError,TypeError,KeyError,AttributeError,ET.ParseError,zipfile.BadZipFile,RuntimeError) as e:
        print('ERROR: '+str(e),file=sys.stderr);return 3
if __name__=='__main__':sys.exit(main())
