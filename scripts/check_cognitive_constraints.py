#!/usr/bin/env python3
"""Validate Salve fixtures against JSON Schema AND the pinned native GBNF engine.
Requires jsonschema==4.25.1 and the executable built from scripts/cognitive-grammar.
No model weights, network inference or simulated grammar implementation.
"""
import argparse
import json
import subprocess
import tempfile
from pathlib import Path
from jsonschema import Draft202012Validator


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--validator', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    resources = root / 'app/src/main/resources/salve'
    schema = json.loads((resources / 'cognitive_reply.schema.json').read_text())
    Draft202012Validator.check_schema(schema)
    validator = Draft202012Validator(schema)
    cases = json.loads((root / 'app/src/test/resources/cognition/constraint_cases.json').read_text())
    with tempfile.TemporaryDirectory(prefix='salve-grammar-') as temp:
        sample = Path(temp) / 'output.json'
        for case in cases:
            sample.write_text(case['text'], encoding='utf-8')
            try:
                schema_valid = validator.is_valid(json.loads(case['text']))
            except json.JSONDecodeError:
                schema_valid = False
            native = subprocess.run([str(args.validator.resolve()), str(resources / 'cognitive_reply.gbnf'), str(sample)],
                                    capture_output=True, text=True, timeout=10)
            if native.returncode not in (0, 1):
                raise AssertionError(f"{case['name']}: grammar engine failed: {native.stderr}")
            assert schema_valid == case['valid'], f"Schema mismatch: {case['name']}"
            assert (native.returncode == 0) == case['valid'], f"GBNF mismatch: {case['name']}"
    print(f"PASS: {len(cases)} cases validated by JSON Schema and native llama.cpp GBNF")

    # The same packaged diagnostic grammar used by the app's multimedia decoder.
    heard_cases = json.loads((root / 'app/src/test/resources/cognition/direct_audio_heard_cases.json').read_text(encoding='utf-8'))
    with tempfile.TemporaryDirectory(prefix='salve-audio-grammar-') as temp:
        sample = Path(temp) / 'heard.json'
        for case in heard_cases:
            sample.write_text(case['text'], encoding='utf-8')
            native = subprocess.run([str(args.validator.resolve()), str(resources / 'direct_audio_heard.gbnf'), str(sample)],
                                    capture_output=True, text=True, timeout=10)
            if native.returncode not in (0, 1):
                raise AssertionError(f"Audio {case['name']}: grammar engine failed: {native.stderr}")
            assert (native.returncode == 0) == case['valid'], f"Audio GBNF mismatch: {case['name']}"
    print(f"PASS: {len(heard_cases)} direct-audio cases validated by native llama.cpp GBNF")

    # Exercise the exact pure C++ marker function the JNI inference path calls.
    order = subprocess.run([str(args.validator.resolve()), '--media-prompt-order-self-test'],
                           capture_output=True, text=True, timeout=10)
    assert order.returncode == 0, f"Native media-prompt order contract failed: {order.stderr}"
    print("PASS: native media prompt ordering; only explicit WAV diagnostic uses text before audio")


    # Generate the actual request-specific lab grammar from the application Java sources
    # and exercise it against the same pinned native validator (not a regex substitute).
    with tempfile.TemporaryDirectory(prefix='salve-object-lab-grammar-') as temp:
        target = Path(temp)
        classes = target / 'classes'
        classes.mkdir()
        source = root / 'app/src/main/java/salve/core/scene'
        compiled = subprocess.run(['javac', '--release', '8', '-encoding', 'UTF-8', '-d', str(classes),
                                   str(source / 'ObjectLab.java'), str(source / 'CoverScene.java'),
                                   str(source / 'ObjectLabModel.java'), str(source / 'ObjectLabActionModel.java'),
                                   str(source / 'NaturalObjectRequest.java'),
                                   str(source / 'NaturalObjectRequestNormalizerLab.java'),
                                   str(source / 'NaturalGeometryCompositionalLab.java'),
                                   str(root / 'scripts/cognitive-grammar/ObjectLabGrammarCases.java')],
                                  capture_output=True, text=True, timeout=60)
        assert compiled.returncode == 0, f"Object lab Java grammar fixture compilation failed: {compiled.stderr}"
        generated = subprocess.run(['java', '-cp', str(classes), 'ObjectLabGrammarCases', str(target)],
                                   capture_output=True, text=True, timeout=30)
        assert generated.returncode == 0, f"Object lab grammar fixture failed: {generated.stderr}"
        manifest = (target / 'manifest.txt').read_text(encoding='utf-8').splitlines()
        for case in manifest:
            grammar, sample, valid = case.split('\t')
            native = subprocess.run([str(args.validator.resolve()), str(target / grammar), str(target / sample)],
                                    capture_output=True, text=True, timeout=10)
            assert native.returncode in (0, 1), f"Object lab native grammar engine failed: {sample}: {native.stderr}"
            assert (native.returncode == 0) == (valid == 'true'), f"Object lab native GBNF mismatch: {sample}: {native.stderr}"
        print(f"PASS: {len(manifest)} actual dynamic object-lab grammar cases validated by native llama.cpp GBNF")


if __name__ == '__main__':
    main()
