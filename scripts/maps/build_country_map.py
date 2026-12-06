"""Build the offline world map from the pinned Natural Earth Map Units release."""
import argparse
import hashlib
import json
import re
import sqlite3
from collections import defaultdict
from pathlib import Path
from urllib.request import urlopen

import shapely as geo
from shapely.geometry import shape, mapping, MultiPolygon

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"
SOURCE = "https://raw.githubusercontent.com/nvkelso/natural-earth-vector/v5.1.2/geojson/ne_10m_admin_0_map_units.geojson"
SHA256 = "57da82be755f4afccd8f3b14251bb2752f5df1395f47d2d86f817470c4a48862"
# Use the extended two-letter field (including XK, GF, GP, MQ, RE and YT).
# Match the catalog's territory codes, never the sovereign parent's code.
OVERRIDES = {"SOL": "SO", "CYN": "CY", "NJM": "SJ"}


def polygons(g):
    if g.geom_type == "Polygon":
        yield g
    elif hasattr(g, "geoms"):
        for part in g.geoms:
            yield from polygons(part)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", nargs="?", type=Path, help="Local unmodified GeoJSON instead of downloading")
    args = parser.parse_args()
    raw = args.source.read_bytes() if args.source else urlopen(SOURCE, timeout=90).read()
    if hashlib.sha256(raw).hexdigest() != SHA256:
        raise ValueError("Unexpected source checksum")
    with sqlite3.connect((ASSETS / "catalog/cities-ru.sqlite").as_uri() + "?mode=ro", uri=True) as db:
        codes = {row[0] for row in db.execute("SELECT DISTINCT countryCode FROM cities")}

    groups = defaultdict(list)
    units = defaultdict(list)
    for feature in json.loads(raw)["features"]:
        props = feature["properties"]
        code = OVERRIDES.get(props["GU_A3"], props["ISO_A2_EH"])
        if not re.fullmatch("[A-Z]{2}", code):
            code = ""
        units[code].append(props["GU_A3"])
        groups[code].extend(polygons(geo.make_valid(shape(feature["geometry"]))))

    keys = sorted(groups)
    # Simplify the coverage together so both sides of each shared border use identical vertices.
    original = [geo.union_all(groups[k]) for k in keys]
    if not geo.coverage_is_valid(original):
        raise ValueError("Source borders do not match")
    simplified = geo.coverage_simplify(original, tolerance=0.12)
    features, kept, omitted = [], set(), 0
    geometries = []
    for code, geometry in zip(keys, simplified):
        parts = list(polygons(geo.set_precision(geometry, 0.0001)))
        largest = max(parts, key=lambda p: p.area)
        # Preserve at least one polygon per code, even for microstates.
        visible = [p for p in parts if p is largest or p.area >= 0.0025]
        omitted += len(parts) - len(visible)
        result = MultiPolygon(visible)
        # Simplification collapses Antarctica's straight South Pole edge to 360 degrees.
        # Restore intermediate vertices only after checking all other edges below.
        if not result.is_valid or result.is_empty:
            raise ValueError(f"Invalid geometry for {code}")
        for p in visible:
            for ring in [p.exterior, *p.interiors]:
                for (x, y), (nx, ny) in zip(ring.coords, list(ring.coords)[1:]):
                    polar = code == "AQ" and y == ny == -90
                    if abs(x) > 180 or abs(y) > 90 or (abs(nx - x) > 180 and not polar):
                        raise ValueError(f"Check antimeridian or coordinates for {code}")
        if code == "AQ":
            result = geo.segmentize(result, 120)
        geometries.append(result)
        kept.add(code)
        features.append(dict(type="Feature", properties={"code": code or None}, geometry=mapping(result)))
    if not geo.coverage_is_valid(geometries):
        raise ValueError("Simplified borders do not match")
    if codes - kept:
        raise ValueError(f"Unmapped catalog codes: {sorted(codes - kept)}")
    out = ASSETS / "maps/countries.geojson"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(dict(type="FeatureCollection", features=features),
                              separators=(",", ":"), allow_nan=False) + "\n", encoding="utf8", newline="\n")
    report = ["# Country map coverage", "", f"Natural Earth 5.1.2, {len(codes)} of {len(codes)} catalog codes mapped.",
              f"Asset size {out.stat().st_size} bytes. Omitted {omitted} small secondary polygons.",
              "All catalog codes retain geometry. Very small shapes can be invisible at screen resolution.",
              "Units without a matching catalog code remain neutral.", "",
              "| Code | In catalog | Natural Earth GU_A3 units |", "|---|---|---|"]
    for code in keys:
        report.append(f"| {code or 'Unassigned'} | {'yes' if code in codes else 'no'} | {', '.join(sorted(units[code]))} |")
    Path(__file__).with_name("coverage.md").write_text("\n".join(report) + "\n", encoding="utf8", newline="\n")
    print(*report[2:4], sep="\n")


if __name__ == "__main__":
    main()
