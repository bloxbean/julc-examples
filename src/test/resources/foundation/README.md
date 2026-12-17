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

Three further candidates add 32 comparisons to the above suite. Each uses the
same reference as its earlier control. Their scope is canonical ledger data.

* AlignedSimpleTransfer uses the spending entry point with an ignored redeemer
  and no datum parameter. A SPEND-only dispatcher rejects all five other
  purposes even with the receiver signature. On JuLC pre21 this costs 200
  applied FLAT bytes. The former 174-byte fixture omitted this check.
  This is specific to a signer check that ignores the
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

## Limits of the candidates

The main file has 242 rows. The 54 supplemental rows retain both decisions.
Three proxy probes still differ (init-two-units, init-same-script-dust and
update-two-units). JuLC rejects all three. The candidates are test fixtures.
Reviewer mutation tests also found differences outside the pinned rows.

* Auction can accept a duplicated item output or an added stake credential.
* Bet can accept an extra output when announcing the winner.
* Identity can accept an extra output or own-input token when adding a delegate.
* Proxy compares payment hashes without distinguishing key and script credentials
  and can accept a changed stake credential on update.

## JuLC cost checks

Run `./gradlew test --tests '*FoundationCostTest'`. The test replays the
existing JuLC control cases and supplemental synthetic transaction contexts.
Run `python3 cost_vectors.py` with cbor2 5.8.0 to regenerate the supplemental
files. The probes need not be balanced transactions.

Each candidate must preserve the JuLC decision and traces, return unit on
success and avoid exhaustion. The test requires a smaller applied FLAT program
and lower CPU and memory for each success under the pinned build's PV11
cost model. Short-circuiting can change the first failure reached. The checks
cover the given inputs and do not guarantee identical diagnostics. Recursive
scans can use JVM stack off-chain.

LeanTokenTransfer scans keys in canonical ledger values directly. An absent
policy allows spending. A present policy requires the target name and receiver
signature. For every output to a different full address, all non-ADA entries
must match both keys. The 21 cases include 11 successes.

LeanProxy reuses the resolved input and checks typed signer and withdrawal
membership. Init requires exactly one name under the policy, the state token at quantity one, and
exactly one output with the payment hash. The shipped CfProxyValidator and both fixtures now reject extra names even for non-unit quantities or burns. Recompiling changes the proxy hash. Existing deployments retain the old behavior. Update and delegation take the first
qualifying output or reference. The 47 cases include 10 successes.

These fixtures emit no traces. Empty-log checks catch new logging. The cost
limits apply only to successes and can depend on the compiler version.
The test prints rejection cases that use more CPU or memory.
