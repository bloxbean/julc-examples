"""Generate supplemental JuLC RegistrySpend inputs with Python 3 and cbor2."""
from pathlib import Path
from cbor2 import CBORTag, dumps


def c(tag, *fields):
    return CBORTag(121 + tag, tuple(fields))


def key(n):
    return bytes([n]) * 28


protocol, registry, other = key(3), key(5), key(7)
cred = c(1, key(9))
params = c(0, registry, cred)
unit = {registry: {b'n': 1}}
rows = []


def ref(datum=params, policy=protocol, form=2):
    value = {b'': {b'': 2000000}, policy: {b'p': 1}}
    return c(0, c(0, cred, c(1)), value, c(form, datum) if form else c(0), c(1))


def case(label, expected, refs=(ref(),), mint=unit, purpose=None, redeemer=c(0)):
    inputs = [c(0, c(0, bytes([2])*32, i), out) for i, out in enumerate(refs)]
    interval = c(0, c(0, c(0), c(1)), c(0, c(2), c(1)))
    tx = c(0, [], inputs, [], 200000, mint, [], {}, interval, [], {}, {}, bytes(32), {}, [], c(1), c(1))
    spend = c(1, c(0, bytes(32), 0), c(1))
    ctx = c(0, tx, redeemer, purpose or spend)
    rows.append([label, str(expected).lower(), dumps(protocol).hex(), dumps(ctx).hex()])


noise = ref(c(0), other)
different = ref(c(0, other, cred))
case('burn', True, mint={registry: {b'n': -1}})
case('large-quantity', True, mint={registry: {b'n': 2**40}})
case('empty-name', True, mint={registry: {b'': 1}})
case('key-credential', True, [ref(c(0, registry, c(0, key(4))))])
case('redeemer-ignored', True, redeemer=42)
case('inline-spent-datum', True, purpose=c(1, c(0, bytes(32), 0), c(0, 15)))
case('wrong-policy', False, mint={other: {b'n': 1}})
case('zero-only', False, mint={registry: {b'n': 0}})
case('empty-token-map', False, mint={registry: {}})
case('zero-then-burn', True, mint={registry: {b'a': 0, b'b': -5}})
case('cancelling-names', True, mint={registry: {b'a': -1, b'b': 1}})
case('late-mint', True, mint={key(i): {b'n': 1} for i in range(1, 6)})
case('only-foreign-nonzero', False, mint={registry: {b'n': 0}, other: {b'n': 1}})
case('many-names', True, mint={registry: {bytes([i]): i+1 for i in range(16)}})
case('missing-ref', False, [])
case('policy-absent', False, [ref(params, other)])
case('late-ref', True, [noise]*8 + [ref()])
case('early-ref', True, [ref()] + [noise]*8)
case('first-matching-good', True, [noise, ref(), different])
case('first-matching-wrong', False, [noise, different, ref()])
case('first-matching-invalid', False, [ref(c(0)), ref()])
case('no-inline', False, [ref(form=0)])
case('hashed-datum', False, [ref(bytes(32), form=1)])
for name, datum in [
    ('non-constructor', 1), ('wrong-tag', c(1, registry, cred)),
    ('missing-credential', c(0, registry)), ('extra-field', c(0, registry, cred, 7)),
    ('wrong-policy-type', c(0, 5, cred)), ('credential-tag', c(0, registry, c(2, key(4)))),
    ('credential-not-constructor', c(0, registry, 1)), ('empty-credential', c(0, registry, c(0))),
    ('credential-arity', c(0, registry, c(1, key(9), 7))),
    ('credential-field-type', c(0, registry, c(1, 4))),
]:
    case(name, False, [ref(datum)])
case('mint-purpose', False, purpose=c(0, registry))
case('reward-purpose', False, purpose=c(2, cred))
case('cert-purpose', False, purpose=c(3, 0, c(0, cred, c(1))))
case('vote-purpose', False, purpose=c(4, c(1, cred)))
case('proposal-purpose', False, purpose=c(5, 0, c(0, 1000, cred, c(6))))
header = 'scenario\tjulc\tparameters\tcontext\n'
Path(__file__).with_name('supplemental.tsv').write_text(header + ''.join('\t'.join(r)+'\n' for r in rows))
