# Offline country geometry

Run from the repository root with Python 3.12. The Android build uses the checked-in asset directly.

```powershell
python -m pip install shapely==2.1.2 numpy==2.5.5
python scripts/maps/build_country_map.py
```

An optional first argument accepts a local copy of the same source. The script checks the SHA-256 before processing. It reads the bundled catalog in read-only mode and writes the GeoJSON and [coverage report](coverage.md).

[Source GeoJSON](https://raw.githubusercontent.com/nvkelso/natural-earth-vector/v5.1.2/geojson/ne_10m_admin_0_map_units.geojson) is Natural Earth Admin 0 Map Units, 1:10m, repository release 5.1.2. [Natural Earth terms](https://www.naturalearthdata.com/about/terms-of-use/) place the data in the public domain. The map is generalized and follows the source boundaries, including its treatment of disputed areas. Coverage checks match codes, not individual city coordinates.

ISO_A2_EH supplies two-letter codes including XK and overseas territories. Explicit associations group SOL with SO, CYN with CY and Jan Mayen with SJ. Unassigned units remain neutral. Multiple units for one code are dissolved. These associations only control fill colors.

The source already splits coastlines at the antimeridian. The generator repairs polygons, simplifies shared edges together at tolerance 0.12 degrees, snaps coordinates to 0.0001 degrees, checks coverage topology and rejects unexpected longitude jumps. It retains holes and the largest part of every group. Secondary polygons below 0.0025 square degrees are omitted. The straight Antarctic polar edge is subdivided. The app projects longitude and latitude linearly into a 2:1 viewport.
