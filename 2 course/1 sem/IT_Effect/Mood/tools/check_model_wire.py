#!/usr/bin/env python3
"""Strict protobuf wire check of our generated ONNX MatMul+Add graph.
No Python onnx package required. Does NOT replace ONNX Runtime testing on Android.
"""
from pathlib import Path
import struct
ROOT = Path(__file__).resolve().parents[1]

def fields(buf):
    idx = 0
    def varint():
        nonlocal idx
        n = shift = 0
        while True:
            assert idx < len(buf), 'truncated varint'
            b = buf[idx]; idx += 1
            n |= (b & 127) << shift
            if b < 128: return n
            shift += 7
            assert shift < 70, 'invalid varint'
    out = []
    while idx < len(buf):
        head = varint()
        field, wire = head >> 3, head & 7
        assert field > 0 and wire in (0, 2), (field, wire)
        if wire == 0:
            value = varint()
        else:
            length = varint()
            assert idx + length <= len(buf), 'truncated message'
            value = buf[idx:idx + length]
            idx += length
        out.append((field, wire, value))
    assert idx == len(buf)
    return out

def one(msg, field):
    f = [value for n, typ, value in fields(msg) if n == field]
    assert len(f) == 1, (field, len(f))
    return f[0]

def many(msg, field):
    return [value for n, typ, value in fields(msg) if n == field]

def dims(msg):
    tensor = one(one(msg, 2), 1)
    assert one(tensor, 1) == 1, 'element type must be float32'
    shape = one(tensor, 2)
    return [one(d, 1) for d in many(shape, 1)]

raw = (ROOT/'app/src/main/assets/mood.onnx').read_bytes()
vocab = (ROOT/'app/src/main/assets/vocab.txt').read_text().splitlines()
assert len(vocab) == 188 and vocab[-1] == '__negation__'
assert one(raw, 1) == 7, 'onnx IR7'
assert one(one(raw, 8), 2) == 13, 'opset13'
graph = one(raw, 7)
assert len(many(graph, 1)) == 2
assert [one(node, 4).decode() for node in many(graph, 1)] == ['MatMul','Add']
assert dims(one(graph, 11)) == [1, len(vocab)]
assert dims(one(graph, 12)) == [1,3]
inits = {one(t, 8).decode():t for t in many(graph, 5)}
assert set(inits) == {'W','B'}
assert [v for n,w,v in fields(inits['W']) if n==1] == [len(vocab),3]
assert [v for n,w,v in fields(inits['B']) if n==1] == [3]
assert one(inits['W'],2) == one(inits['B'],2) == 1
assert len(one(inits['W'],9)) == len(vocab)*3*4
assert len(one(inits['B'],9)) == 3*4
assert all(abs(x) < 1000 for x in struct.unpack(f'<{len(vocab)*3}f',one(inits['W'],9)))
print(f'PASS ONNX protobuf wire structure: {len(raw)} bytes, {len(vocab)} features, IR7/opset13, MatMul+Add')
