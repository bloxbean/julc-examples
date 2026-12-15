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
