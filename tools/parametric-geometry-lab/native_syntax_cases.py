"""Native GBNF syntax test. Semantic validation is separate, in ParametricSceneLab."""
import argparse,subprocess,tempfile
from pathlib import Path
R=Path(__file__).parent
G="GEO2\nO R RECT RED 200 200 0 120 60 ON"
E="EDIT2\nMOVE R 250 250"
cases=[
("geo2",True,G),
("geo2",True,G+"\nO E ELLIPSE BLUE 500 500 0 100 40 ON"),
("geo2",True,"GEO2\nO P REGULAR GREEN 800 800 0 5 35 ON"),
("geo2",True,"GEO2\nO P POLYGON GRAY 400 400 0 - 0,0;80,0;80,20;20,20;20,80;0,80 ON"),
("geo2",True,"GEO2\nO A_1 RECT RED 200.5 200 -23.125 120 60 OFF"),
("geo2",True,G.replace("120 60","-1 60")), # semantically invalid dimensions, native syntax alone must not claim valid shape
("geo2",True,G.replace("120 60","0 60")),
("geo2",True,"GEO2\nO R RECT RED 5 5 0 120 60 ON"),
("geo2",False,"GEO2"),
("geo2",False,G+"\nSEND DATA"),
("geo2",False,G.replace("RECT","SCRIPT")),
("geo2",False,G.replace("RED","PURPLE")),
("geo2",False,G.replace("200 200","NaN 200")),
("geo2",False,G.replace("120 60","0120 60")),
("geo2",False,G.replace("120 60","120.1234 60")),
("geo2",False,"GEO2\nO P POLYGON GRAY 400 400 0 - 0,0;80,0 ON"),
("geo2",False,G+"\n"+"\n".join(f"O X{i} RECT RED 20 20 0 5 5 ON" for i in range(12))),
("edit2",True,E),
("edit2",True,E+"\nROTATE R 90\nSCALE R 2 0.5\nCOLOR R YELLOW\nVISIBLE R OFF"),
("edit2",True,"EDIT2\nMOVE R -1 100"), # semantic boundary rejection
("edit2",False,"EDIT2"),
("edit2",False,E+"\nDELETE ALL"),
("edit2",False,E+" extra"),
("edit2",False,"EDIT2\nCOLOR R PURPLE"),
("edit2",False,"EDIT2\nMOVE R NaN 20"),
("edit2",False,"EDIT2\nMOVE R 10 20\n"+ "\n".join("ROTATE R 90" for _ in range(8))),
]
p=argparse.ArgumentParser();p.add_argument("--validator",type=Path,required=True);a=p.parse_args()
with tempfile.TemporaryDirectory() as d:
    sample=Path(d)/"sample.txt"
    for i,(grammar,valid,value) in enumerate(cases):
        sample.write_text(value,encoding="utf-8")
        run=subprocess.run([str(a.validator.resolve()),str(R/(grammar+".gbnf")),str(sample)],capture_output=True,text=True,timeout=10)
        if run.returncode not in (0,1) or (run.returncode==0)!=valid:raise AssertionError((i,grammar,valid,run.returncode,run.stderr))
print(f"PASS: {len(cases)} native syntax cases; geometry semantics are checked separately")
