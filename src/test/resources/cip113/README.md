# Registry spending benchmark

This is a test-only JuLC predicate. The protocol policy is a parameter. Check
the spending purpose first. Use the first reference whose value contains the
policy and require an inline datum with exactly two fields. The registry
policy is bytes and the credential must be a key or script constructor with
one bytes field. A later reference cannot repair a malformed first match.
At least one name under the registry policy must have a nonzero mint amount.
Burns count. Summing the amounts or checking only the policy would change
the rule.

Run `./gradlew test --tests '*RegistrySpendTest'`. The two original synthetic
cases come from the local JuLC CIP-113 example tests. Regenerate the additional
38 cases with `python3 registry_vectors.py` and cbor2 5.8.0. Each row gives a
scenario, the expected JuLC decision, parameter CBOR and context CBOR in hex.
All five non-spending purposes must reject. Some structural probes such as
zero amounts are deliberately outside normal ledger values.

This experiment exercises a specific spending rule. It does not validate the
whole protocol or establish safety for deployment.

The control deliberately tightens the local source at
`julc-cip113/onchain/src/main/java/com/bloxbean/julc/cip113/onchain/RegistrySpend.java`
(SHA-256 `24130720b6b77595e7104ba5db36dab77957377a4e892af5c68bc3cc17e5858a`).
That version falls back to the first reference input when the protocol policy
is absent. It reads the first datum field and checks mint policy presence.
The benchmark requires a matching reference.
The fixture additionally enforces purpose, datum and credential shape and a
nonzero amount. The optimized version is checked against this stricter
control. The silent fixtures have empty logs and only successes have cost limits.

## JuLC optimization

LeanRegistrySpend registers only a spending handler. The dispatcher rejects
other purposes. Instead of filtering the entire reference list it stops at the
first policy match. After validating both fields and the credential, it scans
the mint map directly and stops at the first nonzero registry entry. No
flattened asset list is built. The two versions can stop at different points
on failure. The test checks the decision and traces, not error text.

With PV11 compact on JuLC 694ff9bb plus the helper changes from 0047282c to
aacb17c1, the maximum applied FLAT size fell from 629 to 421 bytes. Across 14
acceptances, summed CPU fell from 545,082,959 to 285,549,046 and memory from
1,667,394 to 739,951 units. These measurements describe these specific inputs.
The examples build uses its pinned compiler and checks relative improvements
in applied size and each accepted case's budget.
