"""Project integration and static release checks. No ADB. Trust project build scripts before running."""
import argparse, json, os, re, shutil, subprocess, sys, time, zipfile
from pathlib import Path
from xml.etree import ElementTree as ET
import quality as q
import advanced as a

LOCAL_TASK=re.compile(r'(?::[A-Za-z0-9_-]+)+:(?:lint(?:[A-Z][A-Za-z0-9]*)?|test(?:[A-Z][A-Za-z0-9]*UnitTest)?|assemble(?:[A-Z][A-Za-z0-9]*)?|bundle(?:[A-Z][A-Za-z0-9]*)?|compile[A-Z][A-Za-z0-9]*Kotlin|dependencies|check)\Z')

def task_plan(cfg):
    tasks=cfg.get('gradle_tasks',[])
    if not isinstance(tasks,list) or not tasks or any(not isinstance(t,str) or not LOCAL_TASK.fullmatch(t) for t in tasks):
        return q.report([q.finding('local_tasks',q.FAIL,'Explicit module task allowlist only; connected/install/ADB/custom tasks forbidden')],tasks=tasks)
    return q.report([q.finding('local_tasks',q.PASS,'Syntactic local-task allowlist only; Gradle build scripts are executable code')],tasks=tasks)

def command(args,cwd,timeout=30):
    return subprocess.run(args,cwd=cwd,capture_output=True,text=True,errors='replace',timeout=timeout)

def git_identity(root):
    try:
        a=command(['git','rev-parse','HEAD'],root);b=command(['git','status','--porcelain','--untracked-files=normal'],root)
        if a.returncode or b.returncode:return None,None
        return a.stdout.strip(),not bool(b.stdout.strip())
    except (OSError,subprocess.TimeoutExpired):return None,None

def local_build(root,cfg,out_dir,execute=False):
    root=Path(root).resolve(); plan=task_plan(cfg); head,clean=git_identity(root); plan['commit_sha']=head;plan['clean_checkout']=clean
    if plan['gate']!=q.PASS:return plan
    if not execute:
        plan['execution']='NONE (dry plan)';plan['findings'].append(q.finding('build_execution',q.UNKNOWN,'Not run'));plan['gate']=q.UNKNOWN;return plan
    if not head or not clean:return q.report([q.finding('clean_checkout',q.FAIL,'Commit and clean worktree required before execution')],commit_sha=head)
    # Use trusted wrapper; user must disconnect physical devices, build logic is not sandboxed.
    wrapper=root/('gradlew.bat' if os.name=='nt' else 'gradlew')
    if not wrapper.is_file():return q.report([q.finding('wrapper',q.UNKNOWN,'Gradle wrapper not found')])
    out_dir=Path(out_dir).resolve();out_dir.mkdir(parents=True,exist_ok=True); log=out_dir/'gradle.log'; start=time.monotonic()
    args=[str(wrapper),*plan['tasks'],'--console=plain','--no-daemon','--offline']
    with log.open('wb') as f:
        try:r=subprocess.run(args,cwd=root,stdout=f,stderr=subprocess.STDOUT,timeout=int(cfg.get('build_timeout_s',1800)));rc=r.returncode
        except subprocess.TimeoutExpired:rc=None
    after,after_clean=git_identity(root);fs=[q.finding('gradle_exit',q.UNKNOWN if rc is None else q.PASS if rc==0 else q.FAIL,rc),q.finding('source_identity',q.PASS if after==head and after_clean else q.FAIL,{'before':head,'after':after,'clean_after':after_clean})]
    return q.report(fs,commit_sha=head,elapsed_s=round(time.monotonic()-start,2),log=str(log),log_sha256=q.sha(log),note='Offline trusted build only; no direct ADB. Gradle can execute arbitrary project code. Exit code does not prove individual tests or report freshness.')

def config_audit(paths):
    ds=[q.read(p) for p in paths]; fs=[]
    keys=('expected_package','expected_certificate_sha256','benchmark_task','allowed_test_packages','device_frozen','require_baseline_profile','require_16kb_zip_alignment','max_apk_bytes','max_growth_bytes')
    for key in keys:
        vals=[d.get(key) for d in ds];fs.append(q.finding(key,q.PASS if all(v==vals[0] for v in vals) and vals[0] is not None else q.UNKNOWN if all(v==vals[0] for v in vals) else q.FAIL,vals))
    for p,d in zip(paths,ds):
        fs.append(q.finding(Path(p).name+'/benchmark',q.FAIL if 'release' in str(d.get('benchmark_task','')).lower() else q.PASS if d.get('benchmark_task') else q.UNKNOWN,'Reject ReleaseAndroidTest target; actual task graph still requires review'))
    return q.report(fs,note='Relative APK paths deliberately not compared without project root mapping.')

def manifest_policy(path,cfg,is_xml=False):
    m=q.inspect_xml(Path(path).read_text(encoding='utf-8-sig'),cfg.get('expected_package')) if is_xml else q.inspect_apk(path,cfg.get('expected_package'))
    fs=list(m['findings']); flags=m.get('security_flags',{}); policy=cfg.get('manifest_policy',{})
    for key,want in policy.get('flags',{}).items():
        actual=flags.get(key);fs.append(q.finding(key,q.UNKNOWN if actual is None else q.PASS if actual==want else q.FAIL,{'actual':actual,'expected':want}))
    for perm in policy.get('forbidden_permissions',[]):fs.append(q.finding('permission/'+perm,q.FAIL if perm in m.get('permissions',[]) else q.PASS if 'permissions' in m else q.UNKNOWN,'Permission denylist'))
    if 'allowed_exported_components' in policy:
        allowed=policy['allowed_exported_components'];unexpected=[c['name'] for c in m.get('components',[]) if c['exported']=='true' and c['name'] not in allowed];implicit=[c['name'] for c in m.get('components',[]) if c['exported'] not in ('true','false')]
        fs.append(q.finding('exported_allowlist',q.FAIL if unexpected else q.UNKNOWN if implicit or 'components' not in m else q.PASS,{'unexpected':unexpected,'implicit_needs_review':implicit}))
    if 'min_target_sdk' in policy:
        actual=m.get('target_sdk');fs.append(q.finding('target_sdk',q.UNKNOWN if not str(actual).isdigit() else q.PASS if int(actual)>=policy['min_target_sdk'] else q.FAIL,actual))
    if not policy:fs.append(q.finding('manifest_policy',q.UNKNOWN,'Configure project-specific review policy'))
    return q.report(fs,manifest=m,note='Static checks only; review backup/dataExtractionRules, exported component permissions, network config, SDK/privacy, WebView and actual runtime security.')

def bundle(path,jar=None):
    if Path(path).suffix.lower()!='.aab':raise ValueError('AAB required')
    if jar:
        java=shutil.which('java');args=[java,'-jar',str(Path(jar).resolve())] if java and Path(jar).is_file() else None
    else:
        tool=shutil.which('bundletool');args=[tool] if tool else None
    fs=[]
    if args:
        r=subprocess.run([*args,'validate','--bundle='+str(Path(path).resolve())],capture_output=True,text=True,errors='replace',timeout=120);fs.append(q.finding('bundletool_validate',q.PASS if r.returncode==0 else q.FAIL,(r.stdout+'\n'+r.stderr)[-3000:]))
    else:fs.append(q.finding('bundletool_validate',q.UNKNOWN,'Install bundletool or pass --bundletool-jar'))
    x=q.analyze(path);fs.append(q.finding('unique_zip_paths',q.FAIL if x['duplicate_paths'] else q.PASS,x['duplicate_paths']))
    return q.report(fs,artifact=x,note='Does not validate delivered split APK signature, size, ELF/ZIP alignment or store-specific requirements. Validate actual splits separately.')

def dependency_audit(path):
    # Gradle dependency report heuristic, not a vulnerability scanner or complete resolved graph.
    txt=Path(path).read_text(encoding='utf-8-sig',errors='replace');coords={};unresolved=[]
    for line in txt.splitlines():
        m=re.search(r'(?:\+---|\\---)\s+([\w.\-]+):([\w.\-]+):([^\s()]+)(?:\s+->\s+([^\s()]+))?',line)
        if m:
            g,n,v,res=m.groups();coords.setdefault(g+':'+n,set()).add(res or v)
        if ' FAILED' in line or '(n)' in line:unresolved.append(line.strip()[:300])
    return q.report([q.finding('dependency_resolution_review',q.FAIL if unresolved else q.UNKNOWN,'Gradle tree heuristic; inspect actual resolved variant, dependency verification and SBOM')],coordinates={k:sorted(v) for k,v in sorted(coords.items())},multiple_versions={k:sorted(v) for k,v in coords.items() if len(v)>1},unresolved=unresolved,note='Multiple versions across configurations may be legitimate. No CVE lookup or license validation.')

def main(argv=None):
    p=argparse.ArgumentParser(description=__doc__);sub=p.add_subparsers(dest='cmd',required=True)
    for name in ('build','config-audit','manifest-policy','bundle','dependencies'):
        s=sub.add_parser(name);s.add_argument('input',nargs='+' if name=='config-audit' else None);s.add_argument('--config');s.add_argument('--out')
        if name=='build':s.add_argument('--logs',default='quality-logs');s.add_argument('--execute-trusted-local',action='store_true',help='Run trusted Gradle wrapper, disconnect devices first; not sandboxed')
        if name=='manifest-policy':s.add_argument('--xml',action='store_true')
        if name=='bundle':s.add_argument('--bundletool-jar')
    x=p.parse_args(argv)
    try:
        c=q.read(x.config) if x.config else {}; funcs={'build':lambda:local_build(x.input,c,x.logs,x.execute_trusted_local),'config-audit':lambda:config_audit(x.input),'manifest-policy':lambda:manifest_policy(x.input,c,x.xml),'bundle':lambda:bundle(x.input,x.bundletool_jar),'dependencies':lambda:dependency_audit(x.input)}
        r=funcs[x.cmd]();r['module']=x.cmd;return q.emit(r,x.out)
    except (OSError,ValueError,TypeError,KeyError,AttributeError,ET.ParseError,zipfile.BadZipFile,RuntimeError,subprocess.TimeoutExpired) as e:print('ERROR: '+str(e),file=sys.stderr);return 3
if __name__=='__main__':sys.exit(main())
