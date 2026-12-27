"""Optional regeneration with fontTools and Brotli. Production builds use the checked-in subset."""
from pathlib import Path
from fontTools import subset
from fontTools.ttLib import TTFont

root = Path(__file__).resolve().parents[1] / "client"
names = set("person_add logout sports_cricket table_rows bolt forum auto_awesome mic history close".split())
font = TTFont(root / "node_modules/material-symbols/material-symbols-outlined.woff2")
cmap = font.getBestCmap()
found = set()
for lookup in font["GSUB"].table.LookupList.Lookup:
    for table in lookup.SubTable:
        ligatures = getattr(getattr(table, "ExtSubTable", table), "ligatures", {})
        for start, entries in list(ligatures.items()):
            keep = []
            for entry in entries:
                for name in names:
                    if [start] + entry.Component == [cmap[ord(c)] for c in name]:
                        keep.append(entry)
                        found.add(name)
            if keep:
                ligatures[start] = keep
            else:
                del ligatures[start]
assert found == names
selection = subset.Subsetter()
selection.populate(text=" ".join(names))
selection.subset(font)
font.save(root / "src/fonts/symbols.woff2")
