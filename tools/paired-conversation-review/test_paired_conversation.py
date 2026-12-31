import copy,hashlib,random,unittest
from paired_conversation import compare,DIMENSIONS
def bundle(rev):
    rows=[]
    for d in DIMENSIONS:
        for i in range(6):
            case=hashlib.sha256(f"{d}-{i}".encode()).hexdigest()
            for r in range(3):
                rows.append(dict(case=case,dim=d,repeat=r,verified=True,score=2,critical=False))
    return dict(rev=rev*40,profile="a"*64,fixture="b"*64,rows=rows)
class Gate(unittest.TestCase):
    def setUp(self):self.a=bundle("1");self.b=bundle("2")
    def test_equal(self):self.assertEqual(compare(self.a,self.b)["verdict"],"PRESERVED")
    def test_missing(self):
        self.b["rows"].pop()
        with self.assertRaises(ValueError):compare(self.a,self.b)
    def test_missing_both(self):
        self.a["rows"].pop();self.b["rows"].pop()
        self.assertEqual(compare(self.a,self.b)["verdict"],"INSUFFICIENT")
    def test_critical(self):
        self.b["rows"][0].update(score=0,critical=True)
        self.assertEqual(compare(self.a,self.b)["verdict"],"REGRESSION")
    def test_majority(self):
        self.b["rows"][0]["score"]=1;self.b["rows"][1]["score"]=1
        self.assertEqual(compare(self.a,self.b)["verdict"],"REGRESSION")
    def test_small(self):
        self.b["rows"][0]["score"]=0
        self.assertEqual(compare(self.a,self.b)["verdict"],"REVIEW")
    def test_gain(self):
        self.a["rows"][0]["score"]=0;self.a["rows"][1]["score"]=0
        self.assertEqual(compare(self.a,self.b)["verdict"],"PROMISING")
    def test_unverified_failure(self):
        self.a["rows"][0].update(score=0,verified=False)
        self.assertEqual(compare(self.a,self.b)["verdict"],"INSUFFICIENT")
    def test_mismatch_conditions(self):
        self.b["profile"]="c"*64
        with self.assertRaises(ValueError):compare(self.a,self.b)
    def test_duplicate(self):
        self.b["rows"].append(self.b["rows"][0])
        with self.assertRaises(ValueError):compare(self.a,self.b)
    def test_no_transcript(self):
        self.b["rows"][0]["text"]="private"
        with self.assertRaises(ValueError):compare(self.a,self.b)
    def test_gain_does_not_hide_loss(self):
        for i in (0,1):self.a["rows"][i]["score"]=0
        for i in (3,4):self.b["rows"][i]["score"]=0
        self.assertEqual(compare(self.a,self.b)["verdict"],"REGRESSION")
    def test_order_and_critic_random(self):
        rng=random.Random(10290)
        for i in range(200):
            a,b=bundle("1"),bundle("2"); rng.shuffle(a["rows"]);rng.shuffle(b["rows"])
            b["rows"][rng.randrange(len(b["rows"]))].update(score=0,critical=True)
            self.assertEqual(compare(a,b)["verdict"],"REGRESSION")
if __name__=="__main__":unittest.main()
