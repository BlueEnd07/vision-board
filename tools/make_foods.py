#!/usr/bin/env python3
"""After editing app/assets/foods.txt (name|amount|calories|what it looks like|grams of protein), run this to refresh foods.bin and the list in index.html.
Needs: pip install onnxruntime numpy tokenizers, and text_model_int8.onnx + tokenizer.json from
huggingface.co/onnx-community/siglip2-base-patch16-224-ONNX in the folder given as the first argument."""
import struct, sys
from pathlib import Path
import numpy as np, onnxruntime as rt
from tokenizers import Tokenizer
A = Path(__file__).resolve().parent.parent / 'app/assets'; M = Path(sys.argv[1])
foods = [l.split('|') for l in (A / 'foods.txt').read_text().splitlines()]
NOT = ['a person', 'a room', 'an animal', 'a page of text', 'a street', 'an empty plate', 'a landscape', 'a computer screen']
LOOKS = ['a photo of {}.', 'a photo of {}, a type of food.', 'a close-up photo of {} on a plate.']
tok = Tokenizer.from_file(str(M / 'tokenizer.json')).compile(); net = rt.InferenceSession(str(M / 'text_model_int8.onnx'))
unit = lambda x: x / np.linalg.norm(x, axis=-1, keepdims=True)
def embed(texts):
    ids = np.zeros((len(texts), 64), np.int64)
    for i, t in enumerate(texts): e = [x for x in tok.encode(t.lower()).ids if x][:64]; ids[i, :len(e)] = e
    return unit(np.concatenate([net.run(['pooler_output'], {'input_ids': ids[i:i+16]})[0] for i in range(0, len(ids), 16)]))
seen = [f[3] for f in foods if f[3]]
v = np.concatenate([unit(sum(embed([l.format(x) for x in seen]) for l in LOOKS)), embed(['a photo of ' + x for x in NOT])])
q = np.round(v / np.abs(v).max(axis=1, keepdims=True) * 127).astype(np.int8)
(A / 'foods.bin').write_bytes(struct.pack('>i', len(q)) + q.tobytes())
page = A / 'index.html'; s = page.read_text(); i = s.index('const FOODS=`') + 13
page.write_text(s[:i] + '\n'.join('|'.join(f[:3] + f[4:5]) for f in foods) + s[s.index('`', i):])
print(len(foods), 'foods,', len(seen), 'recognisable')
