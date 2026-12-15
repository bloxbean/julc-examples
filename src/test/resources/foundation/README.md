# Foundation replay for JuLC #356

Run `./gradlew test --tests '*FoundationReplayTest'` from the repository root.
This offline test compiles the actual example sources and separate test-only
candidates. It does not change any deployed example, transaction builder or datum.
Never substitute one of the candidates into an existing deployment. Business
rules, encodings and hashes can change.

## Reproduce the references

The 19 raw FLAT programs are from [Cardano Foundation templates](https://github.com/cardano-foundation/cardano-templates/tree/cbc86fc5d5a25daece94666a9e6f1c48368c1c72)
under the accompanying MIT license. With a clean checkout at that commit and
Aiken v1.1.23+8949565, run the following in the examples repository.

```sh
for project in "$templates"/*/onchain/aiken; do
    (cd "$project" && aiken build -t silent) || exit 1
done
python3 src/test/resources/foundation/verify.py "$templates"
```

Set `templates` to the checkout directory. The verifier checks each named
program and removes exactly the blueprint CBOR byte-string envelope. Four
examples have no direct one-to-one script mapping and are omitted here
(factory, lottery, simple wallet and storage). Individual product and funds
scripts with one-to-one mappings are included.

## What the vectors cover

The tab-separated vectors give the source and reference names, scenario,
JuLC expectation, independently replayed Aiken decision, comma-separated
parameter CBOR and the complete ScriptContext CBOR, in hex. Original contexts
include synthetic unit test transactions and additional predicate probes.
The proxy takes separate hash and index arguments in Java and one output
reference in Aiken. The adapter packs only those arguments. It does not
rewrite the redeemer or transaction during replay.

Of 97 original comparisons, 26 decisions differ across 15 scripts. The
test records each such difference and permits convergence. A new disagreement
fails. All 113 cases across the 13 separate candidates require agreement,
including at least one acceptance and one rejection per script. Some synthetic
transactions cannot appear on a ledger. Agreement is limited to these vectors.

| Test source | Difference exercised |
| --- | --- |
| Auction | Strict time bounds and exactly one item return on closing, including a seller reclaim without bids |
| Bet | Strict time bounds for creating, joining and settling |
| Identity | Upper bound before delegate expiry |
| Crowdfund | Withdrawal deadline |
| Vault | Cooldown boundary for finalization |
| Vesting | Strict lower bound for the beneficiary, owner override retained |
| HTLC | Preimage path independent of expiry, strict lower bound for refund |
| Product | FACTORY_MARKER name, unique matching input and output, sole mint, script and inline datum checks |
| Proxy | MINT and SPEND at tag zero, INIT and UPDATE at tag one. Both tag orders are exercised |
| Script logic V1 and V2 | Exactly one name under the policy, script credential distinct from a key credential |
| Token transfer | Requested asset may leave with a receiver signature, foreign tokens may not |
| Wallet funds | INTENT_MARKER name, single matching input, matching burn and exact payment |

For the time probes, an inclusive bound at the deadline fails a strict
comparison. An exclusive bound there can pass. Auction, bet and identity
include both an open endpoint and a one-unit change inside the interval.

## Still different

Escrow encodes addresses and multi-asset values in Aiken, versus key hashes
and integer amounts in Java. Price bet uses an optional player in Aiken and a
byte-string sentinel in Java. These need separate wire-format decisions.
The four escrow and two price bet disagreements are retained as evidence.
Neither belongs in an equivalent-script size comparison.

## Additional lookup comparisons

Three further candidates add 27 comparisons to the above suite. Each uses the
same reference as its earlier control. Their scope is canonical ledger data.

* AlignedSimpleTransfer uses the spending entry point with an ignored redeemer
  and no datum parameter. This is specific to a signer check that ignores the
  datum. It gives no evidence for eliding validation of a typed datum.
* AlignedProductKeys checks one policy with one entry directly and shares the
  quantity lookup across inputs and outputs. This assumes a canonical mint with
  no empty policy maps. Keep AlignedProduct as the flattening control.
* AlignedReveal checks the first output with the requested quantity for an inline
  datum, as in Aiken. It traverses policy maps directly on spending, ignoring ADA
  and rejecting extra names, extra non-ADA policies and wrong quantities. The
  test includes both orders of two matching outputs with different datum forms.
  The recursive scan may consume JVM stack off-chain.

These are opt-in source variants. In particular, the first-output rule in the
anonymous data mint is a business-rule difference from searching for any match.

## Cost comparisons

Run `./gradlew test --tests '*FoundationCostTest' --tests '*FoundationReplayTest'`.
The cost test reuses the original rows and adds synthetic transaction contexts.
To regenerate just the supplemental TSV files, run `python3 cost_vectors.py`
from this directory with cbor2 5.8.0. These are predicate probes. They need
not be balanced transactions.

For each case the test checks the control, candidate and pinned Aiken reference
against their expected decisions, requires unit on success, rejects exhaustion
and compares the JuLC traces. The applied candidate must be smaller in raw FLAT
bytes. On each joint acceptance it must also use less CPU and memory than the
JuLC control under the examples build's PV11 cost model. Aiken costs are not
a release gate. Keep the controls unchanged for future comparisons.

LeanTokenTransfer keeps the optional datum and uses the spending entry point.
It scans keys in canonical ledger values directly. An absent policy allows
spending. A present policy requires the target name and the receiver signature.
For outputs to any different full address, every non-ADA entry must match both
keys. The scan stops at the first decisive key and avoids allocating flattened
asset lists. The 21 scenarios include 11 joint successes. The tests cover late
matches, foreign names and policies, staking credential changes, a missing
input and a non-spending purpose.

These are experimental, test-only source variants. Short-circuiting may change
which failure is reached first. The checks concern validator decisions on the
tested inputs, not diagnostic identity or arbitrary malformed ledger encodings.
Recursive scans can use JVM stack if executed off-chain.

### Proxy

LeanProxy reuses the resolved input and performs typed signer and script
withdrawal membership checks. Init counts unit quantities within the policy,
checks the state name and requires exactly one output with the payment hash.
Update and delegation take the first qualifying output or reference in order.
The seed encoding and redeemer tags stay fixed. The 47 rows include ten joint
acceptances, 33 joint rejections and four differences already present in
AlignedProxy. The four differences stay outside cost comparisons.

| Supplemental probe | Both JuLC versions | Aiken | Reason |
| --- | --- | --- | --- |
| init-two-units | Reject | Accept | JuLC requires a mint quantity of one. |
| init-same-script-dust | Reject | Accept | JuLC counts a second output with the same payment hash even without the policy. |
| init-second-two | Accept | Reject | JuLC counts unit entries. Aiken counts all names under the policy. |
| update-two-units | Reject | Accept | JuLC requires one state token in the input. Aiken checks for the name. |

In particular, the old comment about a single token type overstates the
original JuLC check. Changing this rule would need a separate specification
decision. The proxy cannot be counted as behaviorally equivalent to Aiken.
