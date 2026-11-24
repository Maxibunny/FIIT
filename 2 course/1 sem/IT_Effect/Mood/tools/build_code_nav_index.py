"""Make a reproducible code navigation reference from Kotlin source, no Android SDK needed.

The index uses regex for line-level navigation, not a Kotlin parser. It may list
nested methods in UI classes. It is intended for Ctrl+F and GitHub links.
"""
from pathlib import Path
import re

root = Path(__file__).resolve().parents[1]
source = root / 'app/src/main/java/ru/moodatlas'
lines = [
 '# Индекс функций MoodAtlas 2.2 (генерируется из исходников)', '',
 'Для самостоятельного обновления: `python tools/build_code_nav_index.py`.',
 'Номера строк соответствуют исходникам **в текущем ZIP** и могут сдвигаться после правок.',
 'Индекс построен регулярным выражением: это навигационный указатель, не анализ компилятора.', '',
]
regex = re.compile(r'^\s*(?:override\s+)?(?:(?:private|public|protected|internal|open|suspend|inline|operator|tailrec|infix)\s+)*(?:fun\s+|class\s+|object\s+|data\s+class\s+|interface\s+|val\s+MIGRATION_)([\w_]+)')
count = 0
for path in sorted(source.rglob('*.kt')):
    relative = path.relative_to(root).as_posix()
    names=[]
    for lineno, line in enumerate(path.read_text().splitlines(), 1):
        m=regex.match(line)
        if m:
            names.append((lineno,m.group(1),line.strip()))
    lines += [f'## `{relative}`', '', f'Открыть: [`{path.name}`](../{relative}).', '']
    if names:
        lines += ['| Строка | Элемент | Объявление |','|---:|---|---|']
        for line_no,name,signature in names:
            count+=1
            signature = signature.replace('|', '\\|').replace('`','\\`')
            lines.append(f'| {line_no} | `{name}` | `{signature[:135]}` |')
    else:
        lines.append('Функции не найдены: файл содержит константы/комментарии/данные.')
    lines.append('')
lines.insert(6,f'Всего индексировано объявлений: **{count}** в **{len(list(source.rglob("*.kt")))}** файлах.')
(root/'docs/CODE_NAV_INDEX.md').write_text('\n'.join(lines)+'\n')
print(f'{count} declarations indexed')
