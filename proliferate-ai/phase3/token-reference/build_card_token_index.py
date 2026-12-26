#!/usr/bin/env python3
"""Build an offline card/token producer reference. Forge remains rules authority."""
import argparse
import json
import xml.etree.ElementTree as ET

def build(cards_xml, tokens_xml):
    producers = {}
    for _, card in ET.iterparse(tokens_xml, events=("end",)):
        if card.tag != "card": continue
        if card.findtext("token") != "1":
            card.clear()
            continue
        prop = card.find("prop")
        def field(k):
            return (prop.findtext(k) or "").strip() if prop is not None else ""
        token = {"name": (card.findtext("name") or "").strip(),
                 "text": (card.findtext("text") or "").strip(),
                 "type": field("type"), "colors": field("colors"),
                 "mana_cost": field("manacost"), "mana_value": field("cmc"),
                 "power_toughness": field("pt")}
        for rel in card.findall("reverse-related"):
            producer = (rel.text or "").strip()
            if producer:
                producers.setdefault(producer, []).append({
                    **token, "count_hint": rel.get("count", ""),
                    "exclude_hint": rel.get("exclude", ""),
                    "attach_hint": rel.get("attach", "")})
        card.clear()
    cards = {}
    for _, card in ET.iterparse(cards_xml, events=("end",)):
        if card.tag != "card": continue
        name = (card.findtext("name") or "").strip()
        if name in producers and name not in cards:
            prop = card.find("prop")
            def field(k):
                return (prop.findtext(k) or "").strip() if prop is not None else ""
            cards[name] = {"name": name, "mana_cost": field("manacost"),
                           "mana_value": field("cmc"), "type": field("type"),
                           "color_identity": field("coloridentity"),
                           "oracle_text": (card.findtext("text") or "").strip(),
                           "token_definitions": producers[name]}
        card.clear()
    return {"schema_version": 1,
            "authority": "Supplemental reference only; Forge determines live rules, token creation, owner, controller and activator.",
            "matched_producers": len(cards),
            "unmatched_producers": sorted(set(producers) - set(cards)),
            "cards": dict(sorted(cards.items()))}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("cards_xml")
    parser.add_argument("tokens_xml")
    parser.add_argument("--output", required=True)
    args = parser.parse_args()
    result = build(args.cards_xml, args.tokens_xml)
    with open(args.output, "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, separators=(",", ":"))
    print(result["matched_producers"], "matched;", len(result["unmatched_producers"]), "unmatched")

if __name__ == "__main__": main()
