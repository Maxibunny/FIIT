#!/usr/bin/env python3
"""Rebuild deterministic scikit-learn reference and score 60 HELD-OUT synthetic notes.
This does NOT substitute for Android ONNX Runtime accuracy verification.
"""
from pathlib import Path
import runpy
import numpy as np
ROOT = Path(__file__).resolve().parents[1]
reference = runpy.run_path(str(ROOT / 'tools/build_model.py'))
vectorize = reference['vectorize']
model = reference['model']
train = set(reference['texts'])
examples=[]
for line in (ROOT/'tools/data/manual_eval_60.tsv').read_text(encoding='utf-8').splitlines():
    label, text = line.split('\t', 1)
    assert text not in train, 'test text was in training'
    examples.append((int(label), text))
assert len(examples) == 60
expected = np.array([{-1:0,0:1,1:2}[label] for label,_ in examples])
actual = model.predict(np.array([vectorize(text) for _,text in examples], dtype=np.float32))
correct = int(np.sum(actual == expected))
print(f'Reference model: {correct}/{len(examples)} = {correct/len(examples)*100:.1f}% on 60 manually composed held-out items')
for tone, label in [(0,'negative'),(1,'neutral'),(2,'positive')]:
    mask=expected==tone
    print(f'{label}: {int(np.sum(actual[mask]==tone))}/{int(np.sum(mask))} correct')
print('Limitations: curated synthetic prompts, no random sample of real diary language, no Android-runtime validation.')
