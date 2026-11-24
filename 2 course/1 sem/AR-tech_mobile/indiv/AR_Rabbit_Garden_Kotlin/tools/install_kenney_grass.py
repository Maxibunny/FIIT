#!/usr/bin/env python3
"""Необязательная замена стартовой 3D-травы оригинальным CC0 OBJ из Kenney Nature Kit.

Источники: https://kenney.nl/assets/nature-kit
Размер модели и лицензия: https://flockbay.com/assets/grass-nature-kit/
Нужен интернет; используются только стандартные библиотеки Python 3.
"""
from pathlib import Path
import io
import urllib.request
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'app/src/main/assets/grass.obj'
URLS = [
    'https://kenney.nl/media/pages/assets/nature-kit/37ac38a37b-1677698939/kenney_nature-kit.zip',
]


def download():
    for url in URLS:
        try:
            print('Загружаю официальный пакет Kenney:', url)
            request = urllib.request.Request(url, headers={'User-Agent': 'Mozilla/5.0 RabbitGardenDemo/1.0'})
            with urllib.request.urlopen(request, timeout=45) as response:
                data = response.read(25_000_001)
            if len(data) > 25_000_000 or not data.startswith(b'PK'):
                raise ValueError('Ответ не является ожидаемым ZIP-пакетом')
            return data
        except Exception as ex:
            print('Сайт недоступен:', ex)
    raise RuntimeError('Не удалось скачать исходный архив. Оригинал не заменён.')


def main():
    data = download()
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        candidates = [name for name in archive.namelist()
                      if name.replace('\\', '/').split('/')[-1].lower() == 'grass.obj']
        if not candidates:
            raise RuntimeError('В архиве нет grass.obj. Существующий файл не меняется.')
        # В наборе Kenney grass.obj должен быть ровно одной самостоятельной моделью.
        name = min(candidates, key=len)
        raw = archive.read(name)
    text = raw.decode('utf-8-sig', errors='replace')
    vertices = sum(line.lstrip().startswith('v ') for line in text.splitlines())
    faces = sum(line.lstrip().startswith('f ') for line in text.splitlines())
    if vertices < 12 or faces < 8:
        raise ValueError('Скачанный OBJ не содержит полноценной 3D-геометрии')
    backup = OUT.with_suffix('.fallback.obj')
    if not backup.exists():
        backup.write_bytes(OUT.read_bytes())
    OUT.write_bytes(raw)
    print(f'Готово: Kenney Nature Kit → grass.obj ({vertices} вершин, {faces} граней)')
    print('Оригинальный файл собственного меша сохранён:', backup.name)


if __name__ == '__main__':
    main()
