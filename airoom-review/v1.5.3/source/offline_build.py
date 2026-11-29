from pathlib import Path
import sys
base=Path(__file__).resolve().parent/'dist'
s=(base/'index.html').read_text().replace('<link rel="stylesheet" href="studio.css">','<style>'+(base/'studio.css').read_text()+'</style>')
for name in ('catalog.js','poe-catalog.js','poe-named.js','handoff-knowledge.js','handoff.js','core.js','research-data.js','research.js','plan.js','verified-knowledge.js','studio.js'):
    s=s.replace(f'<script src="{name}"></script>','<script>'+(base/name).read_text().replace('</script','<\\/script')+'</script>')
Path(sys.argv[1]).write_text(s)
