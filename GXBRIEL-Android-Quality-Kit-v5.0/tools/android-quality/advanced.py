"""V4 offline analyzers. No device commands; input provenance remains explicit."""
import argparse, csv, json, math, statistics, re, sys, zipfile, struct, os, subprocess, shutil
from pathlib import Path
from xml.etree import ElementTree as ET
import quality as q

def number(v):
    if isinstance(v,bool): raise ValueError('boolean is not a measurement')
    n=float(v)
    if not math.isfinite(n): raise ValueError('nonfinite measurement')
    return n

def pct(values,p):
    s=sorted(values)
    if not s: return None
    i=(len(s)-1)*p/100; lo=int(i); return s[lo]+(s[min(lo+1,len(s)-1)]-s[lo])*(i-lo)

def summary(v):
    return dict(count=len(v),min=min(v),p50=pct(v,50),p90=pct(v,90),p95=pct(v,95),p99=pct(v,99),max=max(v),mean=statistics.mean(v)) if v else {'count':0}

def budgets(metrics,rules):
    f=[]
    for key,rule in rules.items():
        val=metrics.get(key); limit=number(rule['max']); valid=val is not None
        f.append(q.finding(key,q.UNKNOWN if not valid else q.PASS if number(val)<=limit else q.FAIL,{'actual':val,'max':limit}))
    return f or [q.finding('budgets',q.UNKNOWN,'No approved budgets supplied')]

def frame_csv(path,cfg):
    """One row per unique app surface frame, one selected layer, same measurement interval.
    App frame deadline labels and presentation timestamps are different measurements."""
    with open(path,encoding='utf-8-sig',newline='') as f: rows=list(csv.DictReader(f))
    seen=set(); durations=[]; over=[]; presented=[]; jank=[]; unknown=0; dropped=0
    for r in rows:
        token=r['frame_id'].strip()
        if not token or token in seen: raise ValueError('missing/duplicate frame_id; select one layer and process')
        seen.add(token); duration=number(r['duration_ms'])
        if duration<0: raise ValueError('negative duration')
        durations.append(duration)
        if r.get('overrun_ms','').strip(): over.append(number(r['overrun_ms']))
        label=r.get('jank','').strip().lower()
        if label in ('true','1','yes'):jank.append(True)
        elif label in ('false','0','no'):jank.append(False)
        else:unknown+=1
        state=r.get('presented','').strip().lower()
        if state=='false': dropped+=1
        elif state=='true' and r.get('present_ms','').strip(): presented.append(number(r['present_ms']))
    # Only use reported presentation timestamps, never inverse CPU duration.
    times=sorted(set(presented)); intervals=[b-a for a,b in zip(times,times[1:])]; span=times[-1]-times[0] if len(times)>1 else 0
    metrics={'frames':len(rows),'jank_percent':100*sum(jank)/len(jank) if jank and not unknown else None,'frame_duration_p95_ms':pct(durations,95),'frame_duration_p99_ms':pct(durations,99),'overrun_p95_ms':pct(over,95) if len(over)==len(rows) else None,'presented_interval_fps':1000*(len(times)-1)/span if span>0 else None,'present_interval_p95_ms':pct(intervals,95),'explicit_dropped_frames':dropped}
    fs=[q.finding('sample_size',q.PASS if len(rows)>=cfg.get('min_frames',300) else q.UNKNOWN,len(rows)),*budgets(metrics,cfg.get('frame_budgets',{}))]
    return q.report(fs,metrics=metrics,duration=summary(durations),overrun=summary(over),presentation_interval=summary(intervals),unknown_jank_frames=unknown,known_jank_frames=len(jank),note='Only selected app layer and interval; FPS is an interval estimate from observed unique presentation times, not display refresh or CPU duration. Missing labels prevent full jank rate.')

def series(path,cfg):
    """Normalized memory/thermal/power/GC/network samples; timestamps in seconds."""
    with open(path,encoding='utf-8-sig',newline='') as f: rows=list(csv.DictReader(f))
    times=[number(r['time_s']) for r in rows]
    if any(b<=a for a,b in zip(times,times[1:])):raise ValueError('time_s must strictly increase')
    fields=('pss_mb','rss_mb','java_heap_mb','native_heap_mb','gpu_mb','cpu_percent','thermal_status','power_mw','gc_pause_ms','network_rx_bytes','network_tx_bytes','battery_percent','audio_underruns')
    metrics={}; stats={}
    for key in fields:
        pairs=[(t,number(r[key])) for t,r in zip(times,rows) if r.get(key,'').strip()]
        if not pairs:continue
        v=[x[1] for x in pairs]
        if min(v)<0:raise ValueError('negative '+key)
        stats[key]=summary(v);metrics[key+'_max']=max(v);metrics[key+'_p95']=pct(v,95)
        if len(pairs)>1:
            metrics[key+'_delta']=v[-1]-v[0];metrics[key+'_slope_per_min']=60*(v[-1]-v[0])/(pairs[-1][0]-pairs[0][0])
    metrics['duration_s']=times[-1]-times[0] if len(times)>1 else 0
    fs=[q.finding('sample_count',q.PASS if len(rows)>=cfg.get('min_samples',10) and metrics['duration_s']>=cfg.get('min_duration_s',60) else q.UNKNOWN,len(rows)),*budgets(metrics,cfg.get('series_budgets',{}))]
    return q.report(fs,metrics=metrics,series=stats,note='Endpoint growth is a screening signal, not proof of leak. Counters may reset; power/thermal/GC inputs must be collected and labeled by project tooling.')

def perfetto_export(trace,exe,package,output):
    """Export raw candidate FrameTimeline rows; no automatic jank inference."""
    if not re.fullmatch(r'[A-Za-z0-9_.:]+',package):raise ValueError('invalid process name')
    sql="SELECT a.ts,a.dur,a.surface_frame_token,a.display_frame_token,a.jank_type,a.on_time_finish,a.present_type,a.layer_name,p.name AS process_name FROM actual_frame_timeline_slice a JOIN process p USING(upid) WHERE p.name = '"+package+"' ORDER BY a.ts;"
    exe=shutil.which(exe) or (str(Path(exe).resolve()) if Path(exe).is_file() else None)
    if not exe:return q.report([q.finding('trace_processor',q.UNKNOWN,'Install Perfetto trace_processor_shell')])
    import tempfile
    with tempfile.TemporaryDirectory() as td:
        query=Path(td)/'frames.sql';query.write_text(sql)
        r=subprocess.run([exe,'-q',str(query),str(Path(trace).resolve())],capture_output=True,text=True,errors='replace',timeout=300)
    if r.returncode:return q.report([q.finding('trace_export',q.FAIL,r.stderr[-3000:])])
    Path(output).parent.mkdir(parents=True,exist_ok=True);Path(output).write_text(r.stdout,encoding='utf-8')
    return q.report([q.finding('trace_export',q.PASS,'Raw candidate rows exported'),q.finding('frame_metrics',q.UNKNOWN,'Select layer, interval, validate tokens/presentation semantics and normalize CSV before gates')],trace_sha256=q.sha(trace),output=str(output))

def source_audit(root):
    """Heuristics only. Never reports correctness based on grep."""
    patterns={
      'blocking_wait':r'\b(runBlocking|Thread\.sleep)\s*[({]|\.get\(\s*\d+\s*,\s*TimeUnit',
      'eager_bitmap':r'BitmapFactory\.decode(?:File|Stream|Resource|ByteArray)\s*\(',
      'io_candidate':r'\b(readBytes|readText|writeBytes|writeText|openInputStream|openOutputStream)\s*\(',
      'composition_hotpath':r'\b(maxPreview|sortedBy|sortedWith|groupBy|filterNotNull)\s*\(',
      'render_layers':r'CompositingStrategy\.Offscreen|\.shadow\s*\(|saveLayer\s*\(',
      'per_frame_loop':r'withFrameNanos\s*\{|postFrameCallback\s*\(|while\s*\(\s*true\s*\)',
      'mutable_state':r'mutableStateOf\s*\(|mutableIntStateOf\s*\(|mutableListOf\s*\(',
      'unbounded_cache_candidate':r'ConcurrentHashMap\s*<|mutableMapOf\s*<|HashMap\s*<',
      'native_wait':r'\b(vkDeviceWaitIdle|glFinish|malloc|new\s+\w+)\b',
      'lifecycle_observer':r'GlobalScope\.|collectAsState\s*\(|observeForever\s*\(',
      'build_risk':r'(?i)\b(?:isMinifyEnabled|isShrinkResources)\s*=\s*false|\btargetVariant\s*=',
      'unsafe_connected_task':r'connected\w*ReleaseAndroidTest',
      'dynamic_dependency':r'["\'][^"\'\n]+:[^"\'\n]+:(?:\+|[^"\'\n]+\.\+)["\']',
      'sensitive_log_candidate':r'\b(?:Log\.[vdiew]|println)\s*\(.*(?:token|password|saveJson|secret)',
    }
    pats={k:re.compile(v) for k,v in patterns.items()}; hits=[];count=0
    root=Path(root).resolve()
    for p in root.rglob('*'):
        if not p.is_file() or p.is_symlink() or any(x in ('.git','.gradle','build','node_modules','Library','.idea','__pycache__','vendor','reference') for x in p.relative_to(root).parts):continue
        if p.suffix not in ('.kt','.kts','.java','.cpp','.c','.h','.cs','.gradle','.json','.toml'):continue
        if p.stat().st_size>2*1024*1024:continue
        count+=1
        for i,line in enumerate(p.read_text(encoding='utf-8-sig',errors='replace').splitlines(),1):
            for k,pat in pats.items():
                if pat.search(line):hits.append({'rule':k,'file':p.relative_to(root).as_posix(),'line':i})
    return q.report([q.finding('source_review',q.UNKNOWN,'Heuristic locations only; inspect call context and traces')],files_scanned=count,hits=hits,note='No snippets emitted to avoid accidental secret exposure. False positives expected; no auto-fixes.')

def xml_results(paths,cfg):
    cases=[];lint=[]; files=[]
    for p in paths:
        p=Path(p); root=ET.parse(p).getroot(); files.append({'file':p.name,'sha256':q.sha(p)})
        if root.tag in ('testsuite','testsuites'):
            for c in root.iter('testcase'):
                status='failed' if c.find('failure') is not None or c.find('error') is not None else 'skipped' if c.find('skipped') is not None else 'passed'
                cases.append({'class':c.get('classname'),'name':c.get('name'),'status':status})
        elif root.tag=='issues':
            lint.extend({'id':c.get('id'),'severity':c.get('severity')} for c in root.findall('issue'))
        else:raise ValueError('unsupported XML root: '+root.tag)
    counts={k:sum(c['status']==k for c in cases) for k in ('passed','failed','skipped')}; errors=sum((x['severity'] or '').lower() in ('fatal','error') for x in lint)
    fs=[q.finding('tests',q.FAIL if counts['failed'] else q.PASS if counts['passed']>=cfg.get('min_tests',1) else q.UNKNOWN,counts),q.finding('lint',q.FAIL if errors else q.PASS if any(ET.parse(p).getroot().tag=='issues' for p in paths) else q.UNKNOWN,{'errors':errors,'total':len(lint)})]
    if cfg.get('max_skipped') is not None:fs.append(q.finding('skipped_tests',q.PASS if counts['skipped']<=cfg['max_skipped'] else q.FAIL,counts['skipped']))
    return q.report(fs,tests=counts,lint=lint,artifacts=files,note='Caller must supply fresh reports from exact commit; report presence alone is not provenance.')

def asset_audit(root,cfg):
    """Read PNG headers and optional Pillow for other formats. Report estimated RGBA bytes."""
    try:from PIL import Image
    except ImportError:Image=None
    root=Path(root).resolve(); items=[]; groups={};unknown=0
    for p in root.rglob('*'):
        if not p.is_file() or p.is_symlink() or p.suffix.lower() not in ('.png','.jpg','.jpeg','.webp','.avif','.gif','.bmp'):continue
        if any(s in ('.git','build','.gradle','Library','reference') for s in p.relative_to(root).parts):continue
        digest=q.sha(p);groups.setdefault(digest,[]).append(p.relative_to(root).as_posix());w=h=None
        try:
            if p.suffix.lower()=='.png':
                with p.open('rb') as f:b=f.read(24)
                if b[:8]==b'\x89PNG\r\n\x1a\n' and b[12:16]==b'IHDR':w,h=struct.unpack('>II',b[16:24])
            elif Image:
                with Image.open(p) as im:w,h=im.size
        except (OSError,ValueError,struct.error):pass
        if not w or not h:w=h=None;unknown+=1
        items.append({'file':p.relative_to(root).as_posix(),'bytes':p.stat().st_size,'width':w,'height':h,'rgba_estimate_bytes':w*h*4 if w and h else None})
    metrics={'total_bytes':sum(x['bytes'] for x in items),'largest_rgba_bytes':max(x['rgba_estimate_bytes'] for x in items) if items and not unknown else None,'max_dimension':max(max(x['width'],x['height']) for x in items) if items and not unknown else None}
    return q.report(budgets(metrics,cfg.get('asset_budgets',{})),metrics=metrics,images=sorted(items,key=lambda x:x['bytes'],reverse=True),duplicate_groups=[v for v in groups.values() if len(v)>1],unknown_dimensions=unknown,note='RGBA estimate excludes mipmaps, GPU compression, cache, density scaling and simultaneous residency; no asset removal.')

def screenshot(before,after,cfg):
    try:from PIL import Image,ImageChops
    except ImportError:return q.report([q.finding('pillow',q.UNKNOWN,'Install optional Pillow')])
    with Image.open(before) as a,Image.open(after) as b:
        if a.size!=b.size:return q.report([q.finding('same_viewport',q.FAIL,{'before':a.size,'after':b.size})])
        if a.width*a.height>25_000_000:raise ValueError('image too large')
        a=a.convert('RGB');b=b.convert('RGB'); diff=ImageChops.difference(a,b);tol=int(cfg.get('pixel_tolerance',8)); count=sum(max(px)>tol for px in (diff.get_flattened_data() if hasattr(diff,'get_flattened_data') else diff.getdata())); metrics={'changed_pixel_percent':100*count/(a.width*a.height)}
    return q.report(budgets(metrics,cfg.get('screenshot_budgets',{})),metrics=metrics,before_sha256=q.sha(before),after_sha256=q.sha(after),note='Pixel comparison only; identical deterministic viewport, fixture, font scale, time, animations and system bars required. Intentional design changes require review.')

def save_guard(path,cfg):
    p=Path(path); limit=cfg.get('max_save_bytes',10*1024*1024)
    if not 0<p.stat().st_size<=limit:return q.report([q.finding('size',q.FAIL,'Empty/oversized save')])
    def pairs(xs):
        d={}
        for k,v in xs:
            if k in d:raise ValueError('duplicate JSON key')
            d[k]=v
        return d
    try:d=json.loads(p.read_text(encoding='utf-8-sig'),object_pairs_hook=pairs,parse_constant=lambda x:(_ for _ in ()).throw(ValueError('nonfinite JSON')))
    except (ValueError,UnicodeError,RecursionError):return q.report([q.finding('valid_json',q.FAIL,'Invalid JSON (contents suppressed)')])
    def finite_tree(x):
        if isinstance(x,float):return math.isfinite(x)
        if isinstance(x,dict):return all(finite_tree(v) for v in x.values())
        if isinstance(x,list):return all(finite_tree(v) for v in x)
        return True
    if not finite_tree(d):return q.report([q.finding('finite_json',q.FAIL,'Nonfinite number (contents suppressed)')])
    if not isinstance(d,dict):return q.report([q.finding('object_root',q.FAIL,'Expected JSON object')])
    rules=cfg.get('save_rules',{});fs=[q.finding('json_structure',q.PASS,'Valid JSON object')]
    for key,rule in rules.items():
        v=d
        for part in key.split('.'):
            v=v.get(part) if isinstance(v,dict) else None
        types={'integer':int,'number':(int,float),'string':str,'object':dict,'array':list,'boolean':bool}; typ=rule.get('type'); ok=v is not None and (typ is None or isinstance(v,types[typ]) and (typ=='boolean' or not isinstance(v,bool)))
        if ok and 'allowed' in rule:ok=v in rule['allowed']
        if ok and 'min' in rule:ok=number(v)>=number(rule['min'])
        fs.append(q.finding(key,q.PASS if ok else q.FAIL,'Schema field check; contents suppressed'))
    if not rules:fs.append(q.finding('project_schema',q.UNKNOWN,'Configure project-specific save rules'))
    return q.report(fs,bytes=p.stat().st_size,sha256=q.sha(p),recovery='NOT ASSESSED',note='Read-only structural check. Actual restore, atomic writes, migration and offline-grant correctness require project tests; never use production saves in CI.')

def aggregate(paths,required):
    results={};fs=[]
    for p in paths:
        d=q.read(p); name=d.get('module') or Path(p).stem
        if name in results:raise ValueError('duplicate module report: '+name)
        if d.get('gate') not in (q.PASS,q.FAIL,q.UNKNOWN):raise ValueError('invalid report gate')
        results[name]={'gate':d['gate'],'sha256':q.sha(p),'artifact_sha256':d.get('artifact_sha256')}
    for name in required:
        fs.append(q.finding(name,results.get(name,{}).get('gate',q.UNKNOWN),'Required module gate'))
    if not required:fs.append(q.finding('required_modules',q.UNKNOWN,'No release policy configured'))
    return q.report(fs,modules=results,release_ready='NOT ASSESSED',note='No weighted score overrides blockers; provenance and runtime/store acceptance remain separate.')

def main(argv=None):
    p=argparse.ArgumentParser(description=__doc__);sub=p.add_subparsers(dest='cmd',required=True)
    for name in ('frames','series','source','assets','save','screenshot','test-reports','aggregate','perfetto-export'):
        s=sub.add_parser(name);s.add_argument('input',nargs='+' if name in ('test-reports','aggregate') else None);s.add_argument('--config');s.add_argument('--out');s.add_argument('--context',help='Operator-provided quality_context JSON')
        if name=='screenshot':s.add_argument('after')
        if name=='perfetto-export':s.add_argument('--package',required=True);s.add_argument('--csv',required=True);s.add_argument('--trace-processor',default='trace_processor_shell')
    a=p.parse_args(argv)
    try:
        c=q.read(a.config) if a.config else {}
        funcs={'frames':lambda:frame_csv(a.input,c),'series':lambda:series(a.input,c),'source':lambda:source_audit(a.input),'assets':lambda:asset_audit(a.input,c),'save':lambda:save_guard(a.input,c),'screenshot':lambda:screenshot(a.input,a.after,c),'test-reports':lambda:xml_results(a.input,c),'aggregate':lambda:aggregate(a.input,c.get('required_modules',[])),'perfetto-export':lambda:perfetto_export(a.input,a.trace_processor,a.package,a.csv)}
        r=funcs[a.cmd]();r['module']=a.cmd
        if a.context:r['quality_context']=q.read(a.context)
        return q.emit(r,a.out)
    except (OSError,ValueError,TypeError,KeyError,AttributeError,ET.ParseError,zipfile.BadZipFile,RuntimeError,subprocess.TimeoutExpired) as e:
        print('ERROR: '+str(e),file=sys.stderr);return 3
if __name__=='__main__':sys.exit(main())
