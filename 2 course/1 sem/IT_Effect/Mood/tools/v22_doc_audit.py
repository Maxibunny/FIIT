"""Verify educational documentation links, files and code pointers (not Android compilation)."""
from pathlib import Path
import re
R=Path(__file__).resolve().parents[1]
docs=['00_READ_FIRST','KOTLIN_COMPOSE_FOR_MOODATLAS','ARCHITECTURE_AND_FLOWS',
      'FILE_BY_FILE','DATABASE_SQL_AND_MIGRATIONS','ON_DEVICE_AI_EXPLAINED',
      'SECURITY_BACKUP_EXPLAINED','TESTS_AND_DEFENSE','DEFENSE_MATRIX_20','CODE_NAV_INDEX']
for name in docs:
    path=R/'docs'/f'{name}.md'
    assert path.is_file() and path.stat().st_size>1000, name
    print('PASS document:',name)
checks={
 'full 20-point matrix': all(re.search(r'\b'+key+r'\b', (R/'docs/DEFENSE_MATRIX_20.md').read_text()) for key in 
      ['F1','F2','F3','T1','T2','T3','S1','S2']+[f'C{i}' for i in range(1,13)]),
 'readme learning links': all(f'docs/{x}.md' in (R/'README.md').read_text() for x in docs),
 'catalog-only creation from settings': 'vm.createCatalogTag(tagName, emoji)' in (R/'app/src/main/java/ru/moodatlas/ui/SettingsScreen.kt').read_text(),
 'editor selects its own tag': 'vm.createSavedTag(tagName, emoji)' in (R/'app/src/main/java/ru/moodatlas/ui/Editor.kt').read_text(),
 'Room schema unchanged at v4': 'version = 4' in (R/'app/src/main/java/ru/moodatlas/data/DiaryDatabase.kt').read_text(),
 'No duplicate class/function first lines': True,
}
for path in (R/'app/src/main/java').rglob('*.kt'):
    lines=path.read_text().splitlines()
    if any(a==b and (a.strip().startswith(('internal fun ','fun ','object ','class '))) for a,b in zip(lines,lines[1:])):
        checks['No duplicate class/function first lines']=False
for name,passed in checks.items():
    print(('PASS' if passed else 'FAIL'),name)
assert all(checks.values()),checks
print(f'{len(docs)} docs, {len(checks)} new static checks; these are NOT Android tests.')
