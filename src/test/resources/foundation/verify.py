"""Check the frozen FLAT files against a built tree of cardano-templates."""
import json
from pathlib import Path
import sys

root = Path(__file__).resolve().parent
targets = {
    "AnonymousDataValidator": "anonymous-data",
    "AtomicTxValidator": "atomic-transaction",
    "AuctionValidator": "auction",
    "BetValidator": "bet",
    "CrowdfundValidator": "crowdfund",
    "IdentityValidator": "decentralized-identity",
    "EscrowValidator": "escrow",
    "ProductValidator": "factory/product.",
    "HtlcValidator": "htlc",
    "PaymentSplitterValidator": "payment-splitter",
    "PriceBetValidator": "pricebet",
    "SimpleTransferValidator": "simple-transfer",
    "WalletFundsValidator": "simple-wallet/funds.",
    "TokenTransferValidator": "token-transfer",
    "ProxyValidator": "upgradable-proxy/proxy.",
    "ScriptLogicV1": "upgradable-proxy/script_logic_v_1.",
    "ScriptLogicV2": "upgradable-proxy/script_logic_v_2.",
    "VaultValidator": "vault",
    "VestingValidator": "vesting",
}
for name, path in targets.items():
    project, _, prefix = path.partition("/")
    file = Path(sys.argv[1]) / project / "onchain/aiken/plutus.json"
    blueprint = json.loads(file.read_text())
    if blueprint["preamble"]["compiler"]["version"] != "v1.1.23+8949565":
        raise ValueError("unexpected compiler for " + project)
    codes = {v["compiledCode"] for v in blueprint["validators"] if v["title"].startswith(prefix)}
    code, = codes
    wrapped = bytes.fromhex(code)
    width = {0x58: 1, 0x59: 2, 0x5a: 4}[wrapped[0]]
    flat = bytes.fromhex((root / ("Cf" + name + ".hex")).read_text())
    if int.from_bytes(wrapped[1:1+width], "big") != len(flat) or wrapped[1+width:] != flat:
        raise ValueError("reference drift for " + name)
