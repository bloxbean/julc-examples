"""Regenerate the synthetic cost vectors with Python 3 and cbor2."""
from pathlib import Path
from cbor2 import CBORTag, dumps


def c(tag, *fields):
    return CBORTag(121 + tag, tuple(fields))


def key(n):
    return bytes([n]) * 28


def encode(value):
    return dumps(value).hex()


owner, other, pointer, policy, foreign = map(key, range(1, 6))
own = c(0, bytes(32), 1)
script, wallet = c(1, policy), c(0, owner)
target = {policy: {b'x': 1}}
unrelated = {foreign: {b'y': 1}}


def output(assets=None, address=script, datum=None, stake=c(1)):
    value = {b'': {b'': 4000000}, **(assets or {})}
    inline = c(0) if datum is None else c(2, datum)
    return c(0, c(0, address, stake), value, inline, c(1))


def context(inputs, outputs, signers, purpose, action=c(0), refs=(), withdrawals=None, mint=None):
    interval = c(0, c(0, c(0), c(1)), c(0, c(2), c(1)))
    tx = c(0, inputs, refs, outputs, 200000, mint or {}, [], withdrawals or {},
           interval, signers, {}, {}, bytes(32), {}, [], c(1), c(1))
    return c(0, tx, action, purpose)


def emit(kind, label, expected, params, ctx, reference=None):
    if reference is None:
        reference = expected
    rows.append(['Aligned' + kind, 'Cf' + kind + 'Validator', label, str(expected).lower(),
                 str(reference).lower(), ','.join(map(encode, params)), encode(ctx)])


def write(name):
    header = 'source\treference\tscenario\tjulc\taiken\tparameters\tcontext\n'
    Path(__file__).with_name(name + '-cost.tsv').write_text(header + ''.join('\t'.join(row) + '\n' for row in rows))
    rows.clear()


rows = []
plain = output(address=wallet)
padding = [c(0, c(0, bytes(32), i), plain) for i in range(2, 10)]
paid = output(target, wallet)
leak = output(unrelated, wallet)


def transfer(label, ok, assets=target, outs=(paid,), sig=(owner,), before=(), after=(),
             datum=None, purpose=None, missing=False):
    inputs = [*before] + ([] if missing else [c(0, own, output(assets, datum=datum))]) + [*after]
    spend = c(1, own, c(1) if datum is None else c(0, datum))
    emit('TokenTransfer', label, ok, [owner, policy, b'x'],
         context(inputs, outs, sig, purpose or spend))


transfer('foreign-only-unsigned', True, unrelated, [leak], [])
transfer('wanted-policy-wrong-name', False, {policy: {b'z': 1}})
transfer('wanted-name-last', True, {policy: {b'a': 2, b'x': 3}, foreign: {b'y': 1}})
transfer('extra-name-last', False, outs=[output({policy: {b'x': 2, b'z': 1}}, wallet)])
transfer('extra-policy-last', False, outs=[output({**target, **unrelated}, wallet)])
transfer('foreign-relocked', True, outs=[output(unrelated), paid])
transfer('stake-changed', False, outs=[output(unrelated, stake=c(0, c(0, wallet)))])
transfer('wrong-key', False, sig=[other])
transfer('signature-last', True, sig=[other, pointer, owner])
transfer('several-payments', True, outs=[paid, plain, paid])
transfer('long-clean', True, outs=[plain] * 8 + [paid], before=padding)
transfer('long-leak', False, outs=[plain] * 8 + [leak], after=padding)
transfer('inline-datum', True, datum=c(0, 42))
transfer('missing-input', False, before=padding, missing=True)
transfer('mint-purpose', False, purpose=c(0, policy))
write('transfer')
