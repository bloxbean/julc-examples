"""Regenerate the synthetic cost vectors with Python 3 and cbor2."""
from hashlib import sha3_256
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

txid, index = bytes([9]) * 32, 12
seed = c(0, txid, index)
token = sha3_256(txid + str(index).encode()).digest()
unit = {policy: {token: 1}}
double = {policy: {token: 2}}
datum = c(0, pointer, owner)
state = output(unit, datum=datum)
rotated = output(unit, datum=c(0, foreign, other))
seed_input = c(0, seed, plain)
state_ref = c(0, c(0, bytes([7]) * 32, 0), state)
withdraw = {c(1, pointer): 0}


def proxy(label, ok, ctx, reference=None):
    emit('Proxy', label, ok, [txid, index], ctx, reference)


def init(label, ok, inputs=(seed_input,), outs=(state,), sig=(owner,), mint=unit, reference=None):
    proxy('init-' + label, ok, context(inputs, outs, sig, c(0, policy), c(1), mint=mint), reference)


init('late', True, [*padding, seed_input], [plain] * 8 + [state])
init('wrong-index', False, [c(0, c(0, txid, 13), plain)])
init('unsigned', False, sig=[])
init('missing-inline', False, outs=[output(unit)])
init('missing-owner', False, outs=[output(unit, datum=c(0, pointer))])
init('non-byte-owner', False, outs=[output(unit, datum=c(0, pointer, 7))])
init('empty-outputs', False, outs=[])
init('duplicate-output', False, outs=[state, state])
init('absent-output', False, outs=[plain])
init('second-one', False, mint={policy: {b'a': 1, token: 1}})
init('other-policy', True, mint={**unit, **unrelated})
init('two-units', False, mint=double, outs=[output(double, datum=datum)], reference=True)
init('same-script-dust', False, outs=[output(), state], reference=True)
init('second-two', False, mint={policy: {b'a': 2, token: 1}}, reference=False)


def update(label, ok, outs=(rotated,), sig=(owner, other), source=state, reference=None):
    proxy('update-' + label, ok, context([c(0, own, source)], outs, sig, c(1, own, c(0, datum)), c(1)), reference)


update('rotate', True)
update('old-only', False, sig=[owner])
update('new-only', False, sig=[other])
update('late', True, outs=[plain] * 8 + [rotated])
update('first-match', False, outs=[rotated, state], sig=[owner])
update('absent', False, outs=[plain])
update('no-inline', False, outs=[output(unit)])
update('missing-owner', False, outs=[output(unit, datum=c(0, foreign))])
update('two-units', False, source=output(double, datum=datum), reference=True)


def delegate(label, ok, minting, refs=(state_ref,), withdrawals=withdraw,
             mint=target, source=None):
    purpose = c(0, policy) if minting else c(1, own, c(1))
    inputs = [] if minting else [c(0, own, source or output())]
    proxy(('mint-' if minting else 'spend-') + label, ok,
          context(inputs, [plain], [], purpose, refs=refs, withdrawals=withdrawals,
                  mint=mint if minting else {}))


for minting in [False, True]:
    delegate('delegate', True, minting)
    delegate('late', True, minting, [*padding, state_ref], {wallet: 1, **withdraw})
    delegate('no-reference', False, minting, [])
    delegate('missing-pointer', False, minting,
             refs=[c(0, seed, output(unit, datum=c(0)))])
    delegate('key-credential', False, minting, withdrawals={c(0, pointer): 0})
    delegate('wrong-pointer', False, minting, withdrawals={c(1, other): 0})
    delegate('absent-withdrawal', False, minting, withdrawals={})
delegate('state', False, True, mint=unit)
delegate('state', False, False, source=state)
write('proxy')
