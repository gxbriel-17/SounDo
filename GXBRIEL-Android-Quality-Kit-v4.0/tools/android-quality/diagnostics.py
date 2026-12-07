"""Offline Android diagnostic exports and report comparison. Never executes ADB."""
import argparse,csv,datetime,html,json,math,re,sys
from pathlib import Path
import quality as q
import advanced as a

def gfxinfo(path,cfg):
    """Read PROFILEDATA CSV from dumpsys gfxinfo ... framestats. No present FPS inference."""
    text=Path(path).read_text(encoding='utf-8-sig',errors='replace')
    blocks=text.split('---PROFILEDATA---')
    unique={}; invalid=0; skipped=0; duplicate=0; conflicts=0; tables=0
    for b in blocks[1::2]:
        rows=list(csv.DictReader([s.strip() for s in b.splitlines() if s.strip()]))
        if not rows:continue
        tables+=1
        for row in rows:
            try:
                if int(row.get('Flags','-1'))!=0:skipped+=1;continue
                start=int(row['IntendedVsync']);end=int(row['FrameCompleted']);deadline=int(row.get('FrameDeadline') or 0)
                if not 0<start<=end<2**63-1:raise ValueError('invalid timestamps')
                # Intended vsync is not a globally unique token across windows. Require one selected block.
                if start in unique:
                    duplicate+=1
                    if unique[start]!=(end,deadline):conflicts+=1
                    continue
                unique[start]=(end,deadline)
            except (TypeError,ValueError,KeyError):invalid+=1
    duration=[(end-start)/1e6 for start,(end,d) in unique.items()]
    over=[(end-d)/1e6 for start,(end,d) in unique.items() if start<d<2**63-1]
    metrics={'frames':len(unique),'completion_p95_ms':a.pct(duration,95),'completion_p99_ms':a.pct(duration,99),'completion_over_deadline_percent':100*sum(x>0 for x in over)/len(over) if over and len(over)==len(unique) else None}
    fs=[q.finding('single_window_table',q.PASS if tables==1 and not conflicts else q.UNKNOWN,{'tables':tables,'conflicts':conflicts}),q.finding('sample_size',q.PASS if len(unique)>=cfg.get('min_frames',300) and not invalid else q.UNKNOWN,{'valid':len(unique),'invalid':invalid,'flags_skipped':skipped,'duplicates':duplicate}),*a.budgets(metrics,cfg.get('gfxinfo_budgets',{}))]
    return q.report(fs,metrics=metrics,completion=a.summary(duration),deadline_overrun=a.summary(over),note='Rolling gfxinfo buffer; completion timing is not display presentation, GPU duration, or FrameTimeline jank. Require one window/table and a known capture interval. Do not mix with Macrobenchmark percentiles.')

def logcat(path,cfg):
    """Review previously exported filtered logs. No raw lines/PII in report."""
    text=Path(path).read_text(encoding='utf-8-sig',errors='replace');patterns={
      'fatal_exception':r'FATAL EXCEPTION:', 'anr':r'\bANR in\b|\bInput dispatching timed out\b',
      'oom':r'\bOutOfMemoryError\b|\bFatal signal 6.*oom', 'native_fatal':r'\bFatal signal (?:4|6|7|8|11)\b',
      'strictmode':r'\bStrictMode policy violation\b', 'skipped_frames':r'Skipped \d+ frames!',
      'audio_underrun':r'(?i)audio.*underrun', 'thermal_warning':r'(?i)thermal.*(?:severe|critical|emergency)',
    };hits={key:[] for key in patterns};lines=text.splitlines()
    for i,line in enumerate(lines,1):
        for k,pat in patterns.items():
            if re.search(pat,line):hits[k].append(i)
    metrics={k+'_hits':len(v) for k,v in hits.items()}
    fs=[q.finding('capture_scope',q.UNKNOWN,'Verify package/PID, capture interval and complete logs; regex hits are not unique incidents'),*a.budgets(metrics,cfg.get('logcat_budgets',{}))]
    return q.report(fs,metrics=metrics,line_numbers=hits,lines_scanned=len(lines),source_sha256=q.sha(path),note='Counts matching lines, not crash/ANR rates. No absence-of-errors guarantee; inspect evidence and process scope.')

def latency(path,cfg):
    """Normalized measured events: event_id, scenario, latency_ms. No inference from app CPU."""
    with open(path,encoding='utf-8-sig',newline='') as f:rows=list(csv.DictReader(f))
    ids=set();groups={}
    for row in rows:
        event=row['event_id'].strip();name=row['scenario'].strip();v=a.number(row['latency_ms'])
        if not event or not name or event in ids or v<0:raise ValueError('invalid/duplicate event or negative latency')
        ids.add(event);groups.setdefault(name,[]).append(v)
    fs=[];metrics={};details={}
    for name,v in groups.items():
        details[name]=a.summary(v)
        for k,val in details[name].items():metrics[name+'/'+k]=val
    policy=cfg.get('latency_budgets',{});required_scenarios={k.rsplit('/',1)[0] for k in policy}
    for s in sorted(required_scenarios):fs.append(q.finding(s+'/samples',q.PASS if len(groups.get(s,[]))>=cfg.get('min_latency_samples',20) else q.UNKNOWN,len(groups.get(s,[]))))
    return q.report([*fs,*a.budgets(metrics,policy)],metrics=metrics,scenarios=details,note='Use independently captured monotonic input-to-present or explicitly named startup/audio/operation timing; never confuse pointer callback time with visual presentation latency.')

def report_compare(before,after,cfg):
    old=q.read(before);new=q.read(after);ctx=cfg.get('comparison_context',{});keys=('device','refresh_hz','variant','fixture','compilation','scenario_version');same=all(ctx.get(k) is not None and not isinstance(ctx.get(k),bool) and ctx.get(k)!='' for k in keys) and old.get('quality_context')==ctx and new.get('quality_context')==ctx and old.get('module')==new.get('module')
    fs=[q.finding('comparable_context',q.PASS if same else q.UNKNOWN,'Both reports must include identical complete explicit context')];delta={}
    for k,rule in cfg.get('report_regressions',{}).items():
        x=old.get('metrics',{}).get(k);y=new.get('metrics',{}).get(k)
        try:x=a.number(x);y=a.number(y);d=y-x
        except (ValueError,TypeError):d=None
        if not same:d=None
        if 'max_growth_absolute' in rule:
            fs.append(q.finding(k+'/absolute',q.UNKNOWN if d is None else q.PASS if d<=a.number(rule['max_growth_absolute']) else q.FAIL,d))
        if 'max_growth_percent' in rule:
            percent=100*d/x if d is not None and x>0 else None
            fs.append(q.finding(k+'/relative',q.UNKNOWN if percent is None else q.PASS if percent<=a.number(rule['max_growth_percent']) else q.FAIL,percent))
        delta[k]=d
    if not cfg.get('report_regressions'):fs.append(q.finding('regression_policy',q.UNKNOWN,'Configure budgets'))
    return q.report(fs,delta=delta,before_sha256=q.sha(before),after_sha256=q.sha(after),note='Context is supplied by operator, not authenticated. Compare same metric units and aggregation, same sampling/thermal regime.')

def html_report(paths,output):
    docs=[]
    for path in paths:
        d=q.read(path);docs.append((Path(path).name,q.sha(path),d))
    e=lambda v:html.escape(str(v),quote=True)
    parts=['<!doctype html><html lang="ru"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>GXBRIEL Quality Kit V4</title><style>body{font:16px system-ui,sans-serif;max-width:1100px;margin:40px auto;padding:0 20px;color:#172131;background:#f5f7fb}article{background:white;border:1px solid #dce3ed;border-radius:12px;padding:20px;margin:18px 0}table{width:100%;border-collapse:collapse;font-size:14px;table-layout:fixed}td,th{padding:10px;border-bottom:1px solid #e8ecf1;text-align:left;overflow-wrap:anywhere}th{background:#edf1f7}.PASS{color:#17643c}.FAIL{color:#9e2626}.unknown{color:#805616}small{color:#64748b}pre{white-space:pre-wrap;overflow-wrap:anywhere;font-size:12px}h1{font-size:28px}h2{font-size:20px}</style><h1>GXBRIEL Quality Kit V4 · отчёт проверок</h1><p>Локальный отчёт. Не является разрешением на релиз или подключение телефона. Неизмеренные проверки не равны PASS.</p>']
    for fname,digest,d in docs:
        status=d.get('gate','INFORMATIONAL');cls=status if status in ('PASS','FAIL') else 'unknown';parts.append(f'<article><h2>{e(d.get("module",fname))} — <span class="{cls}">{e(status)}</span></h2><small>{e(fname)} · SHA-256 исходного отчёта {e(digest)}</small>')
        if d.get('metrics'):parts.append('<h3>Метрики</h3><table><tr><th>Название</th><th>Значение</th></tr>'+''.join(f'<tr><td>{e(k)}</td><td>{e(v)}</td></tr>' for k,v in d['metrics'].items())+'</table>')
        parts.append('<h3>Проверки</h3><table><tr><th>Проверка</th><th>Статус</th><th>Детали</th></tr>')
        for f in d.get('findings',[]):
            status=f.get('status','UNKNOWN');cls=status if status in ('PASS','FAIL') else 'unknown';detail=json.dumps(f.get('detail'),ensure_ascii=False)[:1500];parts.append(f'<tr><td>{e(f.get("check"))}</td><td class="{cls}">{e(status)}</td><td>{e(detail)}</td></tr>')
        parts.append('</table>')
        if d.get('note'):parts.append(f'<p><small>{e(d["note"])}</small></p>')
        parts.append('</article>')
    parts.append('</html>');p=Path(output);p.parent.mkdir(parents=True,exist_ok=True);p.write_text('\n'.join(parts),encoding='utf-8');return q.report([q.finding('html_generated',q.PASS,str(p))],note='Rendering succeeded, not a quality gate.')

def main(argv=None):
    p=argparse.ArgumentParser(description=__doc__);sub=p.add_subparsers(dest='cmd',required=True)
    for name in ('gfxinfo','logcat','latency','report-compare','report-html'):
        s=sub.add_parser(name);s.add_argument('input',nargs='+' if name=='report-html' else None);s.add_argument('--config');s.add_argument('--out');s.add_argument('--context',help='Operator-provided quality_context JSON')
        if name=='report-compare':s.add_argument('after')
        if name=='report-html':s.add_argument('--html',required=True)
    x=p.parse_args(argv)
    try:
        c=q.read(x.config) if x.config else {};funcs={'gfxinfo':lambda:gfxinfo(x.input,c),'logcat':lambda:logcat(x.input,c),'latency':lambda:latency(x.input,c),'report-compare':lambda:report_compare(x.input,x.after,c),'report-html':lambda:html_report(x.input,x.html)}
        r=funcs[x.cmd]();r['module']=x.cmd
        if x.context:r['quality_context']=q.read(x.context)
        return q.emit(r,x.out)
    except (OSError,ValueError,TypeError,KeyError,AttributeError,RuntimeError) as e:print('ERROR: '+str(e),file=sys.stderr);return 3
if __name__=='__main__':sys.exit(main())
