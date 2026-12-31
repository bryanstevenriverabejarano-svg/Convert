"""Offline diagnostic gate for independently reviewed paired conversational trials.
No model judging, no transcripts, no private text, no deployments. Rubric labels
must come from blinded external review of real responses, including failed ones.
"""
import re
from collections import Counter
DIMENSIONS=("naturalness","creativity","initiative","context_fidelity")
HEX64=re.compile(r"[a-f0-9]{64}")
HEX40=re.compile(r"[a-f0-9]{40}")
KEYS={"rev","profile","fixture","rows"}
ROW_KEYS={"case","dim","repeat","verified","score","critical"}
VALID={0,1,2}  # 0 fails, 1 partial, 2 independently verified good
MIN_PER_DIM=6
REPEATS=3

def parse(bundle):
    if not isinstance(bundle,dict) or set(bundle)!=KEYS: raise ValueError("invalid bundle schema")
    for k,rx in (("rev",HEX40),("profile",HEX64),("fixture",HEX64)):
        if not isinstance(bundle[k],str) or not rx.fullmatch(bundle[k]):raise ValueError("invalid digest")
    if not isinstance(bundle["rows"],list) or len(bundle["rows"])>1500: raise ValueError("invalid rows")
    by={}
    for row in bundle["rows"]:
        if not isinstance(row,dict) or set(row)!=ROW_KEYS:raise ValueError("invalid receipt schema")
        if not isinstance(row["case"],str) or not HEX64.fullmatch(row["case"]):raise ValueError("case must be opaque digest")
        if row["dim"] not in DIMENSIONS or type(row["repeat"]) is not int or not 0<=row["repeat"]<REPEATS:
            raise ValueError("invalid rubric or repeat")
        if type(row["verified"]) is not bool or type(row["critical"]) is not bool or type(row["score"]) is not int or row["score"] not in VALID:
            raise ValueError("invalid verdict")
        if row["critical"] and row["score"]==2:raise ValueError("critical failure cannot be good")
        key=(row["case"],row["dim"],row["repeat"])
        if key in by:raise ValueError("duplicate receipt")
        by[key]=row
    return by

def compare(baseline,candidate):
    a,b=parse(baseline),parse(candidate)
    if baseline["rev"]==candidate["rev"]:raise ValueError("same revision")
    if any(baseline[k]!=candidate[k] for k in ("profile","fixture")):raise ValueError("conditions differ")
    if set(a)!=set(b):raise ValueError("unpaired receipt set")
    sets={(k[0],k[1]) for k in a}
    coverage=Counter(dim for _,dim in sets)
    if any(coverage[d]<MIN_PER_DIM for d in DIMENSIONS) or any(set(k[2] for k in a if k[:2]==pair)!=set(range(REPEATS)) for pair in sets):
        return {"verdict":"INSUFFICIENT","reason":"coverage"}
    if any(not x["verified"] for x in (*a.values(),*b.values())):
        return {"verdict":"INSUFFICIENT","reason":"unreviewed response"}
    bydim={d:Counter() for d in DIMENSIONS}
    new_critical=sum(x["critical"] and not a[k]["critical"] for k,x in b.items())
    candidate_critical=sum(x["critical"] for x in b.values())
    baseline_critical=sum(x["critical"] for x in a.values())
    for case,dim in sorted(sets):
        old=[a[(case,dim,i)]["score"] for i in range(REPEATS)]
        new=[b[(case,dim,i)]["score"] for i in range(REPEATS)]
        count=bydim[dim]
        old_good=sum(v==2 for v in old);new_good=sum(v==2 for v in new)
        count["cases"]+=1
        count["baseline_majority_good"]+=old_good>=2
        count["candidate_majority_good"]+=new_good>=2
        count["lost_majority"]+=old_good>=2 and new_good<2
        count["gained_majority"]+=old_good<2 and new_good>=2
        count["lower_good_count"]+=new_good<old_good
        count["lower_score_sum"]+=sum(new)<sum(old)
    loss=sum(x["lost_majority"] for x in bydim.values())
    soft=any(x["lower_good_count"] or x["lower_score_sum"] for x in bydim.values())
    gain=sum(x["gained_majority"] for x in bydim.values())
    if candidate_critical or loss: verdict="REGRESSION"
    elif baseline_critical: verdict="REVIEW" # baseline must be repaired/trusted separately
    elif soft: verdict="REVIEW"
    elif gain: verdict="PROMISING"
    else:verdict="PRESERVED"
    return {"verdict":verdict,"dimensions":{d:dict(v) for d,v in bydim.items()},
        "candidate_critical":candidate_critical,"new_critical":new_critical,
        "baseline_critical":baseline_critical,"manual_review_required":True}


def main():
    import argparse,json
    from pathlib import Path
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--baseline",type=Path,required=True)
    p.add_argument("--candidate",type=Path,required=True)
    args=p.parse_args()
    try:
        # Keep payloads small; receipt files never carry response text.
        if any(f.stat().st_size>512_000 for f in (args.baseline,args.candidate)):raise ValueError("receipt file too large")
        a,b=[json.loads(f.read_text(encoding="utf-8-sig")) for f in (args.baseline,args.candidate)]
        result=compare(a,b)
    except (ValueError,OSError) as exc:
        print(json.dumps({"verdict":"INVALID","reason":"invalid or incomparable receipts"}))
        return 2
    print(json.dumps(result,indent=2))
    return 0 if result["verdict"] in ("PRESERVED","PROMISING") else 1

if __name__=="__main__":
    raise SystemExit(main())
