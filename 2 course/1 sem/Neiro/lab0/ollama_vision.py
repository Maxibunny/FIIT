#!/usr/bin/env python3
"""Необязательный эксперимент: отправка JPEG/PNG в локальную Ollama через HTTP.
Запуск: python ollama_vision.py --image assets/sample_dog.jpg --model qwen3-vl:2b
Требования: установленная Ollama и предварительно скачанная vision-модель.
Сторонние Python-пакеты НЕ нужны.
"""
import argparse
import base64
import json
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import URLError, HTTPError


def main():
    parser = argparse.ArgumentParser(description="Описание изображения локальной Ollama")
    parser.add_argument("--image", required=True, help="Путь к JPG/PNG")
    parser.add_argument("--model", default="qwen3-vl:2b", help="Имя установленной vision-модели")
    parser.add_argument("--url", default="http://localhost:11434/api/chat", help="Локальный endpoint Ollama")
    args = parser.parse_args()
    image_path = Path(args.image)
    if not image_path.is_file():
        raise SystemExit(f"Файл не найден: {image_path}")

    # REST API Ollama принимает base64 в массиве messages[].images.
    encoded_image = base64.b64encode(image_path.read_bytes()).decode("ascii")
    request_body = {
        "model": args.model,
        "stream": False,
        "messages": [{
            "role": "user",
            "content": (
                "Рассмотри фотографию. Что на ней изображено? "
                "Если это собака, предположи породу, но прямо укажи, если "
                "по фото точно установить породу нельзя. Ответь кратко по-русски."
            ),
            "images": [encoded_image],
        }],
    }
    req = Request(args.url, data=json.dumps(request_body).encode("utf-8"),
                  headers={"Content-Type": "application/json"}, method="POST")
    try:
        with urlopen(req, timeout=240) as res:
            reply = json.load(res)
    except HTTPError as ex:
        print(f"Ollama HTTP {ex.code}: {ex.read().decode('utf-8', errors='replace')}")
        raise SystemExit(1)
    except URLError as ex:
        raise SystemExit(
            f"Ollama недоступна: {ex}. Запустите приложение Ollama, проверьте "
            "http://localhost:11434 и выполните 'ollama list'."
        )
    print("Модель:", args.model)
    print("Файл:", image_path)
    print("Ответ:\n", reply.get("message", {}).get("content", "(нет ответа)"))


if __name__ == "__main__":
    main()
