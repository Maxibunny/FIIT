/*
Главная идея лабораторной:
- Текстура материала — это изображение: wood.png / ice.png / stone.png.
- Текстура номера — это отдельное PNG-изображение: number1/2/3.png.
- Цвет кубика — НЕ текстура. Цвет передаётся в шейдер как uniform-переменная
  uBaseColor и используется как множитель/тонировка для текстуры материала.
- Смешивание цвета, материала и номера происходит во фрагментном шейдере.

Как объяснять:
- JavaScript подготавливает данные и отправляет их на GPU.
- Vertex shader отвечает за положение вершины на экране и передачу UV/normal дальше.
- Fragment shader отвечает за итоговый цвет каждого пикселя.
- texture(...) в fragment shader берёт цвет из картинки по UV-координате.
- uniform-переменные позволяют менять цвет, текстуры и коэффициенты смешивания
  без пересоздания шейдеров.
*/

'use strict';

// 1. Получение canvas и создание WebGL2-контекста
// Ищем в HTML элемент <canvas id="glcanvas">. Именно в него WebGL будет рисовать 3D-сцену.
const canvas = document.getElementById('glcanvas');

// Создаём WebGL2-контекст. Через объект gl выполняются ВСЕ команды WebGL:
// создание буферов, загрузка текстур, компиляция шейдеров, отрисовка треугольников.
const gl = canvas.getContext('webgl2');

if (!gl) {
  throw new Error('WebGL2 is not supported');
}

// -----------------------------------------------------------------------------
// 2. Элементы интерфейса: ползунки и чекбоксы
// -----------------------------------------------------------------------------
// Объект ui хранит ссылки на HTML-элементы управления.
// Это сделано, чтобы не искать один и тот же input через document.getElementById каждый кадр.
// Эти элементы объявлены в index.html, а здесь мы только получаем доступ к ним.
const ui = {
  // Ползунок вклада базового цвета. Меняет uniform uColorWeight в шейдере.
  colorWeight: document.getElementById('colorWeight'),
  // Ползунок вклада текстуры материала: дерево/лёд/камень. Меняет uMaterialWeight.
  materialWeight: document.getElementById('materialWeight'),
  // Ползунок видимости PNG-номера на кубике. Меняет uNumberWeight.
  numberWeight: document.getElementById('numberWeight'),

  // Чекбокс включает отдельный режим смешивания материала и номера.
  enableMaterialNumberMix: document.getElementById('enableMaterialNumberMix'),

  // Ползунок отдельного смешивания material <-> number. Работает только если чекбокс включён.
  materialNumberMix: document.getElementById('materialNumberMix'),
  materialNumberMixBlock: document.getElementById('materialNumberMixBlock'),

  // Ползунок силы освещения. Передаётся в uLightPower.
  lightPower: document.getElementById('lightPower'),

  // Чекбокс вращения сцены/объектов. Используется в modelMatrix().
  rotateScene: document.getElementById('rotateScene'),
};

// Обновляет числовые подписи рядом с ползунками.
for (const id of ['colorWeight', 'materialWeight', 'numberWeight', 'materialNumberMix', 'lightPower']) {
  const input = document.getElementById(id);
  const output = document.getElementById(id + 'Value');
  const update = () => output.textContent = Number(input.value).toFixed(2);

  input.addEventListener('input', update);
  update();
}

// Включает/отключает отдельный режим смешивания «материал ↔ номер».
// updateMixUi вызывается:
// 1) один раз при запуске файла, чтобы выставить начальное состояние интерфейса;
// 2) каждый раз при изменении чекбокса enableMaterialNumberMix.
// Она НЕ рисует сцену. Она только включает/отключает ползунок materialNumberMix в HTML.
function updateMixUi() {
  const enabled = ui.enableMaterialNumberMix.checked;

  ui.materialNumberMix.disabled = !enabled;
  ui.materialNumberMixBlock.classList.toggle('disabled', !enabled);
}

ui.enableMaterialNumberMix.addEventListener('change', updateMixUi);
updateMixUi();

// Собирает текущие значения интерфейса в один объект.
// Эти значения каждый кадр передаются в шейдеры как uniform-переменные.
// settings() вызывается внутри modelMatrix() и drawObject().
// Она каждый раз читает АКТУАЛЬНЫЕ значения из HTML-интерфейса.
// Благодаря этому можно двигать ползунки во время работы сцены,
// и изменения сразу попадают в следующий кадр отрисовки.
function settings() {
  return {
    colorWeight: Number(ui.colorWeight.value),
    materialWeight: Number(ui.materialWeight.value),
    numberWeight: Number(ui.numberWeight.value),
    enableMaterialNumberMix: ui.enableMaterialNumberMix.checked,
    materialNumberMix: Number(ui.materialNumberMix.value),
    lightPower: Number(ui.lightPower.value),
    rotateScene: ui.rotateScene.checked,
  };
}



// 3. Минимальная математика для 3D-сцены
//    mat4 используется для проекции, вида, переноса, поворота и масштаба.
// mat4 — это небольшой самописный набор функций для матриц 4x4.
// Матрица 4x4 нужна в 3D-графике для:
// - переноса объекта;
// - поворота объекта;
// - масштаба объекта;
// - камеры/view matrix;
// - перспективной проекции/projection matrix.
// В реальных проектах часто используют библиотеку glMatrix, но здесь всё написано вручную,
// чтобы лабораторная не зависела от внешних библиотек.
const mat4 = {
  // create() создаёт единичную матрицу 4x4.
  // Единичная матрица ничего не меняет: объект остаётся на месте, без поворота и масштаба.
  create() {
    return new Float32Array([
      1, 0, 0, 0,
      0, 1, 0, 0,
      0, 0, 1, 0,
      0, 0, 0, 1,
    ]);
  },

  // perspective() создаёт матрицу перспективной проекции.
  // Она делает так, что дальние объекты выглядят меньше, как в реальной камере.
  // Параметры:
  // out    — куда записать результат;
  // fovy   — вертикальный угол обзора в радианах;
  // aspect — отношение ширины canvas к высоте;
  // near/far — ближняя и дальняя плоскости отсечения.
  // Вызывается в render() каждый кадр, потому что размер canvas может меняться.
  perspective(out, fovy, aspect, near, far) {
    const f = 1 / Math.tan(fovy / 2);
    const nf = 1 / (near - far);

    out[0] = f / aspect;
    out[1] = 0;
    out[2] = 0;
    out[3] = 0;

    out[4] = 0;
    out[5] = f;
    out[6] = 0;
    out[7] = 0;

    out[8] = 0;
    out[9] = 0;
    out[10] = (far + near) * nf;
    out[11] = -1;

    out[12] = 0;
    out[13] = 0;
    out[14] = 2 * far * near * nf;
    out[15] = 0;

    return out;
  },

  // multiply() перемножает две матрицы 4x4.
  // В этом проекте используется, например, чтобы получить modelView matrix:
  // modelView = view * model.
  // То есть сначала объект переносится/вращается/масштабируется, потом применяется камера.
  multiply(out, a, b) {
    const a00 = a[0], a01 = a[1], a02 = a[2], a03 = a[3];
    const a10 = a[4], a11 = a[5], a12 = a[6], a13 = a[7];
    const a20 = a[8], a21 = a[9], a22 = a[10], a23 = a[11];
    const a30 = a[12], a31 = a[13], a32 = a[14], a33 = a[15];

    const b00 = b[0], b01 = b[1], b02 = b[2], b03 = b[3];
    const b10 = b[4], b11 = b[5], b12 = b[6], b13 = b[7];
    const b20 = b[8], b21 = b[9], b22 = b[10], b23 = b[11];
    const b30 = b[12], b31 = b[13], b32 = b[14], b33 = b[15];

    out[0] = a00 * b00 + a10 * b01 + a20 * b02 + a30 * b03;
    out[1] = a01 * b00 + a11 * b01 + a21 * b02 + a31 * b03;
    out[2] = a02 * b00 + a12 * b01 + a22 * b02 + a32 * b03;
    out[3] = a03 * b00 + a13 * b01 + a23 * b02 + a33 * b03;

    out[4] = a00 * b10 + a10 * b11 + a20 * b12 + a30 * b13;
    out[5] = a01 * b10 + a11 * b11 + a21 * b12 + a31 * b13;
    out[6] = a02 * b10 + a12 * b11 + a22 * b12 + a32 * b13;
    out[7] = a03 * b10 + a13 * b11 + a23 * b12 + a33 * b13;

    out[8] = a00 * b20 + a10 * b21 + a20 * b22 + a30 * b23;
    out[9] = a01 * b20 + a11 * b21 + a21 * b22 + a31 * b23;
    out[10] = a02 * b20 + a12 * b21 + a22 * b22 + a32 * b23;
    out[11] = a03 * b20 + a13 * b21 + a23 * b22 + a33 * b23;

    out[12] = a00 * b30 + a10 * b31 + a20 * b32 + a30 * b33;
    out[13] = a01 * b30 + a11 * b31 + a21 * b32 + a31 * b33;
    out[14] = a02 * b30 + a12 * b31 + a22 * b32 + a32 * b33;
    out[15] = a03 * b30 + a13 * b31 + a23 * b32 + a33 * b33;

    return out;
  },

  // translate() добавляет перенос объекта на вектор v = [x, y, z].
  // Используется для позиции объекта в сцене: o.pos.
  translate(out, a, v) {
    const x = v[0];
    const y = v[1];
    const z = v[2];

    if (out !== a) {
      out.set(a);
    }

    out[12] = a[0] * x + a[4] * y + a[8] * z + a[12];
    out[13] = a[1] * x + a[5] * y + a[9] * z + a[13];
    out[14] = a[2] * x + a[6] * y + a[10] * z + a[14];
    out[15] = a[3] * x + a[7] * y + a[11] * z + a[15];

    return out;
  },

  // scale() добавляет масштабирование по осям X/Y/Z.
  // Используется для размеров кубиков пьедестала и моделей.
  scale(out, a, v) {
    const x = v[0];
    const y = v[1];
    const z = v[2];

    out[0] = a[0] * x;
    out[1] = a[1] * x;
    out[2] = a[2] * x;
    out[3] = a[3] * x;

    out[4] = a[4] * y;
    out[5] = a[5] * y;
    out[6] = a[6] * y;
    out[7] = a[7] * y;

    out[8] = a[8] * z;
    out[9] = a[9] * z;
    out[10] = a[10] * z;
    out[11] = a[11] * z;

    out[12] = a[12];
    out[13] = a[13];
    out[14] = a[14];
    out[15] = a[15];

    return out;
  },

  // rotateX() поворачивает матрицу вокруг оси X на угол r в радианах.
  // В сцене используется для наклона камеры и, при необходимости, объектов.
  rotateX(out, a, r) {
    const s = Math.sin(r);
    const c = Math.cos(r);

    const a10 = a[4], a11 = a[5], a12 = a[6], a13 = a[7];
    const a20 = a[8], a21 = a[9], a22 = a[10], a23 = a[11];

    if (out !== a) {
      out[0] = a[0];
      out[1] = a[1];
      out[2] = a[2];
      out[3] = a[3];
      out[12] = a[12];
      out[13] = a[13];
      out[14] = a[14];
      out[15] = a[15];
    }

    out[4] = a10 * c + a20 * s;
    out[5] = a11 * c + a21 * s;
    out[6] = a12 * c + a22 * s;
    out[7] = a13 * c + a23 * s;

    out[8] = a20 * c - a10 * s;
    out[9] = a21 * c - a11 * s;
    out[10] = a22 * c - a12 * s;
    out[11] = a23 * c - a13 * s;

    return out;
  },

  // rotateY() поворачивает матрицу вокруг оси Y.
  // Именно этот поворот используется для вращения объектов при включённом rotateScene.
  rotateY(out, a, r) {
    const s = Math.sin(r);
    const c = Math.cos(r);

    const a00 = a[0], a01 = a[1], a02 = a[2], a03 = a[3];
    const a20 = a[8], a21 = a[9], a22 = a[10], a23 = a[11];

    if (out !== a) {
      out[4] = a[4];
      out[5] = a[5];
      out[6] = a[6];
      out[7] = a[7];
      out[12] = a[12];
      out[13] = a[13];
      out[14] = a[14];
      out[15] = a[15];
    }

    out[0] = a00 * c - a20 * s;
    out[1] = a01 * c - a21 * s;
    out[2] = a02 * c - a22 * s;
    out[3] = a03 * c - a23 * s;

    out[8] = a00 * s + a20 * c;
    out[9] = a01 * s + a21 * c;
    out[10] = a02 * s + a22 * c;
    out[11] = a03 * s + a23 * c;

    return out;
  },

  // rotateZ() поворачивает матрицу вокруг оси Z.
  // В текущей сцене почти не нужен, но оставлен для полноты трансформаций.
  rotateZ(out, a, r) {
    const s = Math.sin(r);
    const c = Math.cos(r);

    const a00 = a[0], a01 = a[1], a02 = a[2], a03 = a[3];
    const a10 = a[4], a11 = a[5], a12 = a[6], a13 = a[7];

    if (out !== a) {
      out[8] = a[8];
      out[9] = a[9];
      out[10] = a[10];
      out[11] = a[11];
      out[12] = a[12];
      out[13] = a[13];
      out[14] = a[14];
      out[15] = a[15];
    }

    out[0] = a00 * c + a10 * s;
    out[1] = a01 * c + a11 * s;
    out[2] = a02 * c + a12 * s;
    out[3] = a03 * c + a13 * s;

    out[4] = a10 * c - a00 * s;
    out[5] = a11 * c - a01 * s;
    out[6] = a12 * c - a02 * s;
    out[7] = a13 * c - a03 * s;

    return out;
  },
};

// mat3 используется для матрицы нормалей, чтобы освещение корректно работало
// после поворотов и масштабирования объектов.
const mat3 = {
  create() {
    return new Float32Array([
      1, 0, 0,
      0, 1, 0,
      0, 0, 1,
    ]);
  },

  // normalFromMat4() получает матрицу нормалей из modelView matrix.
  // Нормали нужны для освещения: shader считает dot(normal, lightDirection).
  // Если объект повёрнут или масштабирован, нормаль тоже нужно правильно преобразовать,
  // иначе свет будет падать неправильно.
  normalFromMat4(out, a) {
    const a00 = a[0], a01 = a[1], a02 = a[2];
    const a10 = a[4], a11 = a[5], a12 = a[6];
    const a20 = a[8], a21 = a[9], a22 = a[10];

    const b01 = a22 * a11 - a12 * a21;
    const b11 = -a22 * a10 + a12 * a20;
    const b21 = a21 * a10 - a11 * a20;

    let det = a00 * b01 + a01 * b11 + a02 * b21;

    if (!det) {
      out.set([
        1, 0, 0,
        0, 1, 0,
        0, 0, 1,
      ]);
      return out;
    }

    det = 1 / det;

    out[0] = b01 * det;
    out[1] = (-a22 * a01 + a02 * a21) * det;
    out[2] = (a12 * a01 - a02 * a11) * det;

    out[3] = b11 * det;
    out[4] = (a22 * a00 - a02 * a20) * det;
    out[5] = (-a12 * a00 + a02 * a10) * det;

    out[6] = b21 * det;
    out[7] = (-a21 * a00 + a01 * a20) * det;
    out[8] = (a11 * a00 - a01 * a10) * det;

    return out;
  },
};


// -----------------------------------------------------------------------------
// 4. Вершинный шейдер
//    Получает координаты вершин, нормали и UV-координаты.
//    UV-координаты передаются дальше во фрагментный шейдер для выборки текстур.
// -----------------------------------------------------------------------------

// UV — это 2D-координаты на текстуре.
// Они показывают, какую часть картинки надо взять для конкретной вершины/пикселя.


// vertexShaderSource — выполняется на GPU для каждой вершины объекта.
// Его задача: превратить локальные координаты вершины в экранные координаты
// и передать во фрагментный шейдер нормаль и UV-координату.
const vertexShaderSource = `#version 300 es

// Атрибуты приходят из VBO/VAO:
in vec3 aVertexPosition;  // координата вершины модели;
in vec3 aVertexNormal;    // нормаль вершины для освещения;
in vec2 aTextureCoord;    // UV-координата для выборки из текстуры.

// Uniform-переменные задаются из JavaScript перед drawElements().
// Они одинаковые для всех вершин текущего объекта.
uniform mat4 uProjectionMatrix;
uniform mat4 uModelViewMatrix;
uniform mat3 uNormalMatrix;

// out-переменные уходят из vertex shader во fragment shader.
// GPU интерполирует их между вершинами треугольника для каждого пикселя.
out vec3 vNormal;
out vec2 vTextureCoord;

void main() {
  // Переводим вершину из координат модели в координаты камеры.
  vec4 viewPosition = uModelViewMatrix * vec4(aVertexPosition, 1.0);

  // Переводим вершину в экранные координаты для вывода на canvas.
  gl_Position = uProjectionMatrix * viewPosition;

  // Преобразуем нормаль вершины для корректного освещения.
  vNormal = normalize(uNormalMatrix * aVertexNormal);

  // Передаём UV-координаты во фрагментный шейдер для чтения текстуры.
  vTextureCoord = aTextureCoord;
}`;

// -----------------------------------------------------------------------------
// 5. Фрагментный шейдер
//    Здесь выполняется главное требование лабораторной:
//    цвет кубика + текстура материала + текстура номера смешиваются в один цвет.
// -----------------------------------------------------------------------------

// fragmentShaderSource — выполняется на GPU для каждого пикселя/фрагмента треугольника.
// Именно здесь выполняется главное текстурирование лабораторной:
// материал + номер + цвет + освещение.
const fragmentShaderSource = `#version 300 es
precision highp float;  // Задаём высокую точность вычислений float в шейдере.

in vec3 vNormal;  // Нормаль приходит из вершинного шейдера. Нужна для расчёта освещения.
in vec2 vTextureCoord;  // UV-координаты приходят из вершинного шейдера. Нужны, чтобы брать цвет из текстуры.

uniform vec4 uBaseColor;  // обычный цвет RGBA. Это НЕ текстура.
uniform sampler2D uMaterialTexture;  // Текстура материала: дерево, лёд, камень
uniform sampler2D uNumberTexture;  // Текстура номера

// Коэффициенты из HTML-ползунков.
// Они позволяют менять вклад цвета, материала и номера без изменения кода шейдера.
uniform float uColorWeight;      // Вклад базового цвета из HTML-ползунка.
uniform float uMaterialWeight;   // Вклад текстуры материала из HTML-ползунка.
uniform float uNumberWeight;     // Вклад текстуры номера из HTML-ползунка.
uniform bool uUseNumberTexture;  // Нужно ли вообще использовать текстуру номера.
uniform bool uEnableMaterialNumberMix;  // Включён ли отдельный режим смешивания материала и номера.
uniform float uMaterialNumberMix;  // Значение смешивания материал ↔ номер.
uniform float uLightPower;  // Сила освещения из HTML-ползунка.

out vec4 fragColor;  // Выходной цвет пикселя. Именно он попадёт на экран.

void main() {
  // Берём цвет из текстуры материала и из текстуры номера по UV-координатам.
  vec4 materialTexture = texture(uMaterialTexture, vTextureCoord);
  vec4 numberTexture = texture(uNumberTexture, vTextureCoord);
 
  // Ограничиваем вклад цвета, материала, номера от 0 до 1
  float colorW = clamp(uColorWeight, 0.0, 1.0);
  float materialW = clamp(uMaterialWeight, 0.0, 1.0); 
  float numberW = clamp(uNumberWeight, 0.0, 1.0);

  // Цвет — это НЕ текстура. Это обычный RGB-множитель.
  // Он окрашивает результат, но не заменяет изображение текстуры.
  vec3 colorOnlyLayer = uBaseColor.rgb * colorW;  // Создаём отдельный цветовой слой.


  // tint — коэффициент окрашивания текстуры.
  // При colorW = 0 текстура не окрашивается.
  // При colorW = 1 текстура полностью тонируется цветом объекта.
  // vec3(1.0) — белый цвет без окрашивания; uBaseColor.rgb — RGB-цвет объекта без alpha.
  vec3 tint = mix(vec3(1.0), uBaseColor.rgb, colorW);
  

  // Материал окрашивается базовым цветом кубика.
  // Умножаем текстуру материала на цветовой оттенок.
  // Так цвет окрашивает текстуру, но не заменяет её.
  vec3 materialLayer = materialTexture.rgb * tint;


  // materialW задаёт вклад материала:
  // 0.0 — пьедестал полностью чёрный, 1.0 — видна текстура материала, окрашенная цветом.
  vec3 materialSide = materialLayer * materialW;


  // Складываем цветовой слой и слой материала.
  // Это основа объекта без номера.
  vec3 baseWithoutNumber = colorOnlyLayer + materialSide;
  
  // Изначально итоговый цвет равен основе без номера.
  vec3 finalColor = baseWithoutNumber;


  // Для кубиков пьедестала поверх материала добавляется текстура номера.
  // Важно: номер НЕ умножается на цвет кубика.
  // Поэтому белая внутренняя часть PNG-номера остаётся белой,
  // а цветовой вклад влияет только на материал/основной слой.
  // Для загруженных моделей uUseNumberTexture = false, поэтому номер не рисуется.
  
  // Если для объекта разрешён номер, накладываем его.
  if (uUseNumberTexture) {
    // Берём прозрачность номера из alpha-канала PNG.
    // Умножаем её на ползунок numberW.
    float numberAlpha = clamp(numberTexture.a, 0.0, 1.0) * numberW;

    vec3 numberColor = numberTexture.rgb;   // Берём RGB-цвет номера из текстуры.
    vec3 numberOnlySide = numberColor * numberAlpha;  // Отдельный слой только номера с учётом прозрачности.

    // Обычное наложение номера поверх материала по alpha.
    // Где alpha номера большая — видно номер.
    // Где alpha маленькая — видно материал.
    vec3 materialWithNumber = baseWithoutNumber * (1.0 - numberAlpha) + numberColor * numberAlpha;

    // Если включён отдельный режим смешивания материала и номера.
    if (uEnableMaterialNumberMix) {
      float t = clamp(uMaterialNumberMix, 0.0, 1.0);  // Ограничиваем значение смешивания от 0 до 1.

      // Смешиваем основу без номера и слой номера.
      // t = 0 — только материал/цвет.
      // t = 1 — только номер.
      finalColor = mix(baseWithoutNumber, numberOnlySide, t);
    } else {
      // Если отдельный режим выключен,
      // используем обычное alpha-наложение номера.
      finalColor = materialWithNumber;
    }
  }

  // Простое диффузное освещение, чтобы объекты выглядели объёмными.
  vec3 normal = normalize(vNormal);  // Нормализуем нормаль, чтобы её длина была 1.
  vec3 lightDirection = normalize(vec3(0.35, 0.85, 0.55));   // Направление света в сцене.
  
  // Считаем диффузное освещение через скалярное произведение.
  // Чем сильнее нормаль смотрит на свет, тем ярче пиксель.
  float diffuse = max(dot(normal, lightDirection), 0.0);
  
  // dot — это скалярное произведение двух векторов.
  // показывает, насколько нормаль поверхности направлена к свету:
  // Умножаем x на x, y на y, z на z и складываем:
  // 1 — смотрит прямо на свет, 0 — боком/от света.
  // max(..., 0.0) нужен, чтобы свет не стал отрицательным, если поверхность отвернута от источника.


  vec3 lighting = vec3(0.50) + vec3(0.78) * diffuse;   // Итоговый свет: базовая яркость + диффузная часть.

  finalColor *= lighting * clamp(uLightPower, 0.2, 2.0);  // Умножаем итоговый цвет на освещение и силу света.

  // Записываем финальный цвет пикселя.
  // RGB ограничиваем от 0 до 1, alpha берём из базового цвета.
  fragColor = vec4(clamp(finalColor, 0.0, 1.0), uBaseColor.a);
  // clamp — ограничивает число в заданных пределах.
}`;



// -----------------------------------------------------------------------------
// 6. Компиляция и линковка шейдерной программы
// -----------------------------------------------------------------------------

// compileShader() компилирует один шейдер: либо vertex, либо fragment.
// Вызывается из createProgram().
// Если в GLSL-коде ошибка, функция выбросит Error с текстом ошибки компиляции.
function compileShader(type, source) {
  // Тип шейдера задаётся параметром type.
  // Если передали gl.VERTEX_SHADER — WebGL создаёт вершинный шейдер.
  // Если передали gl.FRAGMENT_SHADER — WebGL создаёт фрагментный шейдер.
  // Сам текст шейдера лежит в source, но его роль WebGL понимает именно по type.
  // Мы сами передаём type из createProgram():
  // gl.VERTEX_SHADER или gl.FRAGMENT_SHADER.
  // WebGL получает эту константу и по ней создаёт нужный тип шейдера.
  const shader = gl.createShader(type);

  gl.shaderSource(shader, source);
  gl.compileShader(shader);

  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    const info = gl.getShaderInfoLog(shader);
    gl.deleteShader(shader);
    throw new Error(info);
  }

  return shader;
}

// createProgram() создаёт полную GPU-программу из двух шейдеров:
// vertex shader + fragment shader.
// После linkProgram программа готова к использованию через gl.useProgram(program).
function createProgram(vs, fs) {
  const p = gl.createProgram();

  gl.attachShader(p, compileShader(gl.VERTEX_SHADER, vs));
  gl.attachShader(p, compileShader(gl.FRAGMENT_SHADER, fs));
  gl.linkProgram(p);

  if (!gl.getProgramParameter(p, gl.LINK_STATUS)) {
    throw new Error(gl.getProgramInfoLog(p));
  }

  return p;
}

// Создаём шейдерную программу и получаем адреса атрибутов/uniform-переменных.
const program = createProgram(vertexShaderSource, fragmentShaderSource);

// loc хранит адреса переменных внутри GPU-программы program.
// Имена берутся из GLSL-шейдеров: aVertexPosition, uBaseColor и т.д.
// getAttribLocation ищет входы вершинного шейдера для данных из VBO.
// getUniformLocation ищет uniform-переменные для данных из JavaScript.
// В loc лежат не сами значения, а "куда отправлять" цвет, матрицы, текстуры и ползунки./ Например: gl.uniform4fv(loc.baseColor, o.color) отправляет цвет объекта в uBaseColor.
const loc = {
  aPos: gl.getAttribLocation(program, 'aVertexPosition'),
  aNormal: gl.getAttribLocation(program, 'aVertexNormal'),
  aUv: gl.getAttribLocation(program, 'aTextureCoord'),

  projection: gl.getUniformLocation(program, 'uProjectionMatrix'),
  modelView: gl.getUniformLocation(program, 'uModelViewMatrix'),
  normalMatrix: gl.getUniformLocation(program, 'uNormalMatrix'),

  baseColor: gl.getUniformLocation(program, 'uBaseColor'),
  materialTexture: gl.getUniformLocation(program, 'uMaterialTexture'),
  numberTexture: gl.getUniformLocation(program, 'uNumberTexture'),

  colorWeight: gl.getUniformLocation(program, 'uColorWeight'),
  materialWeight: gl.getUniformLocation(program, 'uMaterialWeight'),
  numberWeight: gl.getUniformLocation(program, 'uNumberWeight'),
  useNumberTexture: gl.getUniformLocation(program, 'uUseNumberTexture'),
  enableMaterialNumberMix: gl.getUniformLocation(program, 'uEnableMaterialNumberMix'),
  materialNumberMix: gl.getUniformLocation(program, 'uMaterialNumberMix'),
  lightPower: gl.getUniformLocation(program, 'uLightPower'),
};




// -----------------------------------------------------------------------------
// 7. Создание VAO/VBO/IBO для геометрии
//    В буферы отправляются позиции, нормали, UV-координаты и индексы.
// -----------------------------------------------------------------------------

// VBO (Vertex Buffer Object) — буфер на GPU, где хранятся данные вершин:
// координаты, нормали, UV-координаты.
//
// IBO (Index Buffer Object) — буфер индексов на GPU.
// Он говорит WebGL, в каком порядке брать вершины для построения треугольников.
//
// VAO (Vertex Array Object) — объект-настройка.
// Он запоминает, какие VBO подключены к каким атрибутам шейдера.
// Благодаря VAO не нужно каждый кадр заново настраивать все vertexAttribPointer.
//
// Нормали — направления, куда смотрит поверхность.
// Нужны для освещения: по ним шейдер понимает, яркая грань или тёмная.


// createMesh() превращает обычные JavaScript-массивы геометрии в WebGL-буферы.
// На вход приходит объект geometry:
// - positions: координаты вершин;
// - normals: нормали;
// - uvs: UV-координаты;
// - indices: индексы треугольников.
// На выходе получаем mesh с VAO и количеством индексов для drawElements().
// Вызывается для куба и для каждой OBJ-модели.
function createMesh(geometry) {
  const vao = gl.createVertexArray();  // Создаём VAO — контейнер настроек вершинных атрибутов.
  gl.bindVertexArray(vao);  // Делаем этот VAO активным, чтобы все настройки записались в него.

  // Создаёт один VBO и подключает его к атрибуту шейдера.
  // Вспомогательная функция attrib() создаёт один VBO для одного атрибута.
  // Например:
  // - positions идут в aVertexPosition с size=3;
  // - normals идут в aVertexNormal с size=3;
  // - uvs идут в aTextureCoord с size=2.
  function attrib(data, location, size) {
    const buffer = gl.createBuffer();  // Создаём VBO — буфер для одного массива данных.

    gl.bindBuffer(gl.ARRAY_BUFFER, buffer);  // Делаем этот VBO активным как ARRAY_BUFFER.
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(data), gl.STATIC_DRAW);  // Загружаем JS-массив data в виде Float32Array на GPU.

    // Объясняем WebGL, как читать данные из VBO:
    // location — куда в шейдер передавать,
    // size — сколько чисел на одну вершину.
    gl.vertexAttribPointer(location, size, gl.FLOAT, false, 0, 0);

    // Включаем этот атрибут, чтобы шейдер начал получать данные.
    gl.enableVertexAttribArray(location);
  }

  attrib(geometry.positions, loc.aPos, 3);    // VBO с координатами вершин → aVertexPosition.
  attrib(geometry.normals, loc.aNormal, 3);   // VBO с нормалями → aVertexNormal.
  attrib(geometry.uvs, loc.aUv, 2);   // VBO с UV-координатами → aTextureCoord.

  const indexBuffer = gl.createBuffer();  // Создаём IBO — буфер индексов.

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, indexBuffer);  // Подключаем IBO к текущему VAO.

  const Type = geometry.positions.length / 3 > 65535 ? Uint32Array : Uint16Array;  // Если вершин больше 65535, нужны 32-битные индексы, иначе хватит 16-битных.

  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Type(geometry.indices), gl.STATIC_DRAW);  // Загружаем индексы треугольников на GPU.
  gl.bindVertexArray(null);  // Отключаем VAO, чтобы случайно дальше его не менять.

   // Возвращаем mesh — готовый объект для отрисовки.
  return {
    vao,  // VAO хранит все настройки VBO/IBO.
    count: geometry.indices.length,  // Количество индексов, сколько рисовать.
    indexType: Type === Uint32Array ? gl.UNSIGNED_INT : gl.UNSIGNED_SHORT,  // Тип индексов для gl.drawElements().
  };
}



// -----------------------------------------------------------------------------
// 8. Загрузка текстур
//    Сначала создаётся белая 1x1 заглушка, затем при image.onload
//    реальное изображение загружается в GPU.
// -----------------------------------------------------------------------------

// makeTextureFromUrl() загружает картинку из файла и превращает её в WebGL-текстуру.
// Важно: загрузка изображения асинхронная. Поэтому сначала создаётся белая 1x1 текстура-заглушка,
// а настоящая картинка загружается позже в обработчике image.onload.
// Вызывается ниже при создании объекта textures.
function makeTextureFromUrl(url, options = {}) {
  const texture = gl.createTexture();  // Создаём пустой объект текстуры на GPU.

  gl.bindTexture(gl.TEXTURE_2D, texture);  // Делаем эту текстуру активной для настройки.

  // Сразу создаём белую 1x1 текстуру-заглушку.
  // Она нужна, пока настоящая картинка ещё не загрузилась.
  gl.texImage2D(
    gl.TEXTURE_2D,              // Работаем с обычной 2D-текстурой.
    0,                          // Уровень mipmap: основной уровень.
    gl.RGBA,                    // Внутренний формат хранения: RGBA.
    1,                          // Ширина заглушки: 1 пиксель.
    1,                          // Высота заглушки: 1 пиксель.
    0,                          // Border всегда 0 в WebGL.
    gl.RGBA,                    // Формат входных данных: RGBA.
    gl.UNSIGNED_BYTE,           // Каждый канал цвета хранится как byte 0..255.
    new Uint8Array([255, 255, 255, 255]) // Белый пиксель: R,G,B,A.
  );

  const image = new Image();  // Создаём HTML-объект изображения.

  // image.onload вызывается браузером автоматически, когда PNG/JPG полностью загрузился.
  // Только внутри onload можно безопасно передавать изображение в gl.texImage2D.
  image.onload = () => {
    gl.bindTexture(gl.TEXTURE_2D, texture);  //выбираем нужную текстуру для записи картинки. 

    // Переворачивает изображение по Y, чтобы UV отображались правильно.
    gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);

    // Загружаем настоящее изображение в текстуру.
    gl.texImage2D(
      gl.TEXTURE_2D,      // Загружаем в 2D-текстуру.
      0,                  // Основной уровень mipmap.
      gl.RGBA,            // Храним как RGBA.
      gl.RGBA,            // Картинка тоже читается как RGBA.
      gl.UNSIGNED_BYTE,   // Цветовые каналы 0..255.
      image               // Само загруженное изображение.
    );

    // Фильтр уменьшения текстуры.
    // Использует mipmap, чтобы текстура вдали выглядела лучше.
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
    
    // Фильтр увеличения текстуры.
    // LINEAR сглаживает пиксели при приближении.
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);

    // Настройка повторения по оси U/S.
    // Для номеров clamp=true, чтобы PNG не повторялся по краям.
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, options.clamp ? gl.CLAMP_TO_EDGE : gl.REPEAT);
    
    // Настройка повторения по оси V/T.
    // CLAMP_TO_EDGE прижимает край, REPEAT повторяет текстуру.
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, options.clamp ? gl.CLAMP_TO_EDGE : gl.REPEAT);

    gl.generateMipmap(gl.TEXTURE_2D);  // Создаём mipmap-уровни для корректного отображения вдали.
  };

  // Запускаем загрузку картинки по пути url.
  // После загрузки автоматически вызовется image.onload.
  image.src = url;

  // Сразу возвращаем текстуру.
  // Сначала в ней белая заглушка, позже image.onload заменит её картинкой.
  return texture;
}


// Все текстуры проекта.
// stone/wood/ice — материалы для кубиков.
// number1/number2/number3 — PNG-номера для пьедестала.
// white — белая заглушка для объектов без отдельной текстуры номера.
// textures — общий справочник всех WebGL-текстур, которые используются в сцене.
// Каждый ключ хранит не картинку, а WebGLTexture — объект, находящийся на стороне GPU.
const textures = {
  stone: makeTextureFromUrl('./assets/textures/stone.png'),
  wood: makeTextureFromUrl('./assets/textures/wood.png'),
  ice: makeTextureFromUrl('./assets/textures/ice.png'),

  number1: makeTextureFromUrl('./assets/textures/number1.png', { clamp: true }),
  number2: makeTextureFromUrl('./assets/textures/number2.png', { clamp: true }),
  number3: makeTextureFromUrl('./assets/textures/number3.png', { clamp: true }),

  white: null,
};

textures.white = (() => {
  const t = gl.createTexture();

  gl.bindTexture(gl.TEXTURE_2D, t);

  gl.texImage2D(
    gl.TEXTURE_2D,
    0,
    gl.RGBA,
    1,
    1,
    0,
    gl.RGBA,
    gl.UNSIGNED_BYTE,
    new Uint8Array([255, 255, 255, 255])
  );

  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);

  return t;
})();



// 9. Геометрия куба
//    У каждой грани есть позиции, нормали и UV-координаты от 0 до 1.

// createCubeGeometry() создаёт геометрию куба вручную без OBJ-файла.
// Куб состоит из 6 граней. Каждая грань имеет 4 отдельные вершины.
// Отдельные вершины нужны, потому что у каждой грани своя нормаль и своя UV-развёртка.
// Возвращаемые массивы потом передаются в createMesh().
function createCubeGeometry() {
  const positions = [];  // Координаты всех вершин куба.
  const normals = [];  // Нормали вершин. Нужны, чтобы шейдер мог посчитать освещение.
  const uvs = [];  // UV-координаты. Нужны, чтобы текстура правильно ложилась на грань.
  const indices = [];  // Индексы вершин.Они говорят, из каких вершин собирать треугольники.

  // faces хранит 6 граней куба.
  // Каждая грань хранит:
  // 1) нормаль грани;
  // 2) четыре вершины этой грани. грани.
  const faces = [
    [[0, 0, 1], [[-1, -1, 1], [1, -1, 1], [1, 1, 1], [-1, 1, 1]]],
    [[0, 0, -1], [[1, -1, -1], [-1, -1, -1], [-1, 1, -1], [1, 1, -1]]],
    [[0, 1, 0], [[-1, 1, 1], [1, 1, 1], [1, 1, -1], [-1, 1, -1]]],
    [[0, -1, 0], [[-1, -1, -1], [1, -1, -1], [1, -1, 1], [-1, -1, 1]]],
    [[1, 0, 0], [[1, -1, 1], [1, -1, -1], [1, 1, -1], [1, 1, 1]]],
    [[-1, 0, 0], [[-1, -1, -1], [-1, -1, 1], [-1, 1, 1], [-1, 1, -1]]],
  ];

  // UV-координаты для одной квадратной грани.
  // Они идут от 0 до 1, поэтому текстура занимает всю грань.
  const faceUv = [
    [0, 0],
    [1, 0],
    [1, 1],
    [0, 1],
  ];

  // Проходим по всем 6 граням куба.
  for (const [n, ps] of faces) {
    const start = positions.length / 3;  // индекс первой вершины текущей грани.

    // У каждой грани 4 вершины.
    for (let i = 0; i < 4; i++) {
      positions.push(...ps[i]);  // Добавляем координаты i-й вершины грани.
      normals.push(...n);   // Добавляем нормаль грани для этой вершины.
      uvs.push(...faceUv[i]);  // Добавляем UV-координату для этой вершины.
    }

    // Из 4 вершин квадрата делаем 2 треугольника.
    indices.push(start, start + 1, start + 2, start, start + 2, start + 3);
  }

  // Возвращаем готовую геометрию куба.
  return {
    positions,
    normals,
    uvs,
    indices,
  };
}



// 10. Простейший OBJ-парсер
//     Читает v, vt, vn и f из model.obj.

// parseIndex() обрабатывает индексы из OBJ-файла.
// В OBJ индексация начинается с 1, а в JavaScript-массивах — с 0.
// Поэтому положительный индекс уменьшается на 1.
// Отрицательные индексы OBJ считаются от конца массива — это тоже поддерживается.
function parseIndex(token, length) {
  const i = parseInt(token, 10);  // Преобразуем строку индекса в число.

  if (Number.isNaN(i)) {  // Если индекса нет или он неправильный — возвращаем undefined.
    return undefined;
  }

  return i < 0 ? length + i : i - 1;   // Если индекс отрицательный, считаем его от конца массива.
}

// normalOf() вычисляет нормаль треугольника по трём точкам.
// Используется как запасной вариант, если в OBJ-файле нет нормалей vn.
// Формула основана на векторном произведении двух сторон треугольника.
function normalOf(a, b, c) {
  // Вектор u — сторона треугольника от точки a к точке b.
  const ux = b[0] - a[0];
  const uy = b[1] - a[1];
  const uz = b[2] - a[2];

  // Вектор v — сторона треугольника от точки a к точке c.
  const vx = c[0] - a[0];
  const vy = c[1] - a[1];
  const vz = c[2] - a[2];

  // Векторное произведение u × v даёт нормаль к плоскости треугольника.
  const nx = uy * vz - uz * vy;
  const ny = uz * vx - ux * vz;
  const nz = ux * vy - uy * vx;

  // Длина нормали. Если получился 0, берём 1, чтобы не делить на 0.
  const len = Math.hypot(nx, ny, nz) || 1;

  // Возвращаем нормализованную нормаль длиной 1.
  return [
    nx / len,
    ny / len,
    nz / len,
  ];
}

// planarUv() создаёт простые UV-координаты из позиции вершины.
// Используется как запасной вариант, если в OBJ-файле нет vt.
// Это не идеальная развёртка, но позволяет модели всё равно получить текстуру.
function planarUv(p) {
  return [
    p[0] * 0.5 + 0.5,  // X переводим в диапазон примерно 0..1.
    p[2] * 0.5 + 0.5,  // Z переводим в диапазон примерно 0..1.
  ];
}

// parseOBJ() читает текст OBJ-файла и превращает его в geometry для createMesh().
// Поддерживаются строки:
// v  — позиция вершины;
// vt — UV-координата;
// vn — нормаль;
// f  — грань.
// MTL здесь отдельно не разбирается: материал модели задаётся вручную через textures в JavaScript.
function parseOBJ(text) {
  const vp = [];
  const vt = [];
  const vn = [];

  const positions = [];
  const uvs = [];
  const normals = [];
  const indices = [];

  const lines = text.split(/\r?\n/);   // Делим весь OBJ-текст на отдельные строки.

  // push() добавляет одну вершину из OBJ-токена формата v/vt/vn.
  // Если vt или vn отсутствуют, используются запасные planarUv() и fallbackNormal.
  const push = (token, fallbackNormal) => {
    const parts = token.split('/');  // Делим токен "12/5/8" на ["12", "5", "8"].

    const p = vp[parseIndex(parts[0], vp.length)];   // Берём позицию вершины по индексу из OBJ.

    if (!p) {  // Если позиции нет, такую вершину пропускаем.
      return;
    }

    // Берём UV из OBJ, а если его нет — создаём простые UV.
    const t = vt[parseIndex(parts[1], vt.length)] || planarUv(p);

    // Берём нормаль из OBJ, а если её нет — используем нормаль грани.
    const n = vn[parseIndex(parts[2], vn.length)] || fallbackNormal;

    positions.push(p[0], p[1], p[2]);  // Добавляем координаты вершины в итоговый массив.
    uvs.push(t[0], t[1]);  // Добавляем UV-координаты вершины.
    normals.push(n[0], n[1], n[2]);  // Добавляем нормаль вершины.
    indices.push(indices.length);  // Индекс равен порядковому номеру добавленной вершины.
  };

  // Проходим по всем строкам OBJ-файла.
  for (const raw of lines) {
    const line = raw.trim();   // Убираем пробелы в начале и конце строки.

    if (!line || line.startsWith('#')) {  // Пустые строки и комментарии OBJ пропускаем.
      continue;
    }

    const p = line.split(/\s+/);   // Делим строку OBJ на части по пробелам.

    if (p[0] === 'v') {  // Строка v — координата вершины.
      vp.push([Number(p[1]), Number(p[2]), Number(p[3])]);  // Сохраняем позицию вершины.
    } else if (p[0] === 'vt') {   // Строка vt — UV-координата.
      vt.push([Number(p[1]), Number(p[2])]);  // Сохраняем UV.
    } else if (p[0] === 'vn') {  // Строка vn — нормаль.
      vn.push([Number(p[1]), Number(p[2]), Number(p[3])]);  // Сохраняем нормаль.
    } else if (p[0] === 'f') {  // Строка f — грань модели.
      const tokens = p.slice(1);  // Берём все вершины грани после буквы f.

       // Берём первые три позиции, чтобы посчитать нормаль грани.
      const p0 = vp[parseIndex(tokens[0].split('/')[0], vp.length)];
      const p1 = vp[parseIndex(tokens[1].split('/')[0], vp.length)];
      const p2 = vp[parseIndex(tokens[2].split('/')[0], vp.length)];

      if (!p0 || !p1 || !p2) {  
        continue;  // Если хотя бы одной точки нет, грань пропускаем.
      }

      const fn = normalOf(p0, p1, p2);  // Считаем запасную нормаль грани.

      // OBJ-грань может быть не только треугольником.
      // Поэтому делим её на треугольники веером.
      for (let i = 1; i < tokens.length - 1; i++) {
        push(tokens[0], fn);  // Первая вершина треугольника.
        push(tokens[i], fn);  // Вторая вершина треугольника.
        push(tokens[i + 1], fn);  // Третья вершина треугольника.
      }
    }
  }

  return {
    positions,
    uvs,
    normals,
    indices,
  };
}

// Нормализует размер загруженной модели, чтобы разные OBJ удобно стояли на сцене.
// normalizeGeometryScale() приводит импортированную OBJ-модель к удобному размеру.
// Разные OBJ могут быть огромными или маленькими. Эта функция:
// 1) находит границы модели;
// 2) вычисляет центр;
// 3) сдвигает модель в центр;
// 4) масштабирует так, чтобы максимальный размер стал targetSize.
// Вызывается в loadModel().
function normalizeGeometryScale(geometry, targetSize = 1.0) {
  const positions = geometry.positions;

  let minX = Infinity;
  let minY = Infinity;
  let minZ = Infinity;

  let maxX = -Infinity;
  let maxY = -Infinity;
  let maxZ = -Infinity;

  for (let i = 0; i < positions.length; i += 3) {
    minX = Math.min(minX, positions[i]);
    minY = Math.min(minY, positions[i + 1]);
    minZ = Math.min(minZ, positions[i + 2]);

    maxX = Math.max(maxX, positions[i]);
    maxY = Math.max(maxY, positions[i + 1]);
    maxZ = Math.max(maxZ, positions[i + 2]);
  }

  const centerX = (minX + maxX) * 0.5;
  const centerY = (minY + maxY) * 0.5;
  const centerZ = (minZ + maxZ) * 0.5;

  const maxSize = Math.max(
    maxX - minX,
    maxY - minY,
    maxZ - minZ,
    0.0001
  );

  const scale = targetSize / maxSize;

  const normalized = [];

  for (let i = 0; i < positions.length; i += 3) {
    normalized.push(
      (positions[i] - centerX) * scale,
      (positions[i + 1] - centerY) * scale,
      (positions[i + 2] - centerZ) * scale
    );
  }

  return {
    ...geometry,
    positions: normalized,
  };
}

// Загружает OBJ из папки assets/models/<folder>/model.obj и превращает его в mesh.
// loadModel() асинхронно загружает model.obj из папки assets/models/<folder>.
// async/await нужен, потому что fetch работает не мгновенно.
// Последовательность:
// 1) fetch получает текст OBJ-файла;
// 2) parseOBJ разбирает вершины/UV/нормали/грани;
// 3) normalizeGeometryScale нормализует размер;
// 4) createMesh загружает геометрию в GPU-буферы.
async function loadModel(folder, targetSize) {
  const objText = await fetch(`./assets/models/${folder}/model.obj`).then(r => r.text());
  const geometry = normalizeGeometryScale(parseOBJ(objText), targetSize);

  return createMesh(geometry);
}




// -----------------------------------------------------------------------------
// 11. Объекты сцены
// -----------------------------------------------------------------------------
// cubeMesh создаётся один раз и переиспользуется всеми тремя кубиками пьедестала.
// Это эффективнее, чем создавать три одинаковых набора VBO/IBO.
const cubeMesh = createMesh(createCubeGeometry());
const objects = [];

// Общие настройки трёх мест пьедестала.
// Важно: модели сверху используют ТЕ ЖЕ color/material, что и кубик под ними.
// Поэтому ползунки цвета и материала визуально одинаково работают
// и на пьедестале, и на импортированной OBJ-модели.
const pedestalSlots = {
  first: {
    color: [1.0, 0.82, 0.18, 1],
    material: textures.wood,
    number: textures.number1,
  },
  second: {
    color: [0.10, 0.72, 1.0, 1],
    material: textures.ice,
    number: textures.number2,
  },
  third: {
    color: [1.0, 0.23, 0.12, 1],
    material: textures.stone,
    number: textures.number3,
  },
};

// Создаёт три кубика пьедестала.
// Каждый кубик имеет:
// - отдельный цвет,
// - отдельную текстуру материала,
// - отдельную текстуру номера.
// addPedestals() заполняет массив objects тремя кубиками пьедестала.
// Важно: она НЕ рисует кубики напрямую. Она только добавляет описания объектов.
// Реальная отрисовка произойдёт позже в render() -> drawObject().
function addPedestals() {
  objects.push(
    {
      type: 'pedestal',
      name: '1',
      mesh: cubeMesh,
      pos: [0, -1.05, 0],
      rot: [0, 0, 0],
      scale: [1.05, 1.15, 1.05],
      color: pedestalSlots.first.color,
      material: pedestalSlots.first.material,
      number: pedestalSlots.first.number,
    },
    {
      type: 'pedestal',
      name: '2',
      mesh: cubeMesh,
      pos: [-3, -1.25, 0],
      rot: [0, 0, 0],
      scale: [1.05, 0.95, 1.05],
      color: pedestalSlots.second.color,
      material: pedestalSlots.second.material,
      number: pedestalSlots.second.number,
    },
    {
      type: 'pedestal',
      name: '3',
      mesh: cubeMesh,
      pos: [3, -1.42, 0],
      rot: [0, 0, 0],
      scale: [1.05, 0.78, 1.05],
      color: pedestalSlots.third.color,
      material: pedestalSlots.third.material,
      number: pedestalSlots.third.number,
    }
  );
}

// Загружает несколько дополнительных OBJ-объектов на сцену.
// Каждая модель сверху теперь получает цвет и материал своего пьедестала:
// - снеговик слева берёт синий цвет и wood-текстуру от пьедестала 2;
// - печка/бутылка в центре берёт жёлтый цвет и ice-текстуру от пьедестала 1;
// - камень справа берёт красный цвет и stone-текстуру от пьедестала 3.
// Номера на моделях НЕ рисуются: number оставлен белой заглушкой,
// а uUseNumberTexture для type='model' выключается в drawObject().
// addModels() загружает три OBJ-модели и добавляет их в массив objects.
// Эта функция async, потому что каждая модель грузится через fetch().
// main() ждёт await addModels(), чтобы модели появились до запуска render().
async function addModels() {
  const snowman = await loadModel('snowman', 1.55);
  const stove = await loadModel('stove', 1.55);
  const boulder = await loadModel('boulder', 1.25);

  objects.push(
    {
      type: 'model',
      name: 'snowman',
      mesh: snowman,
      pos: [-3.0, 0.55, 0],
      rot: [0, 0.05, 0],
      scale: [1, 1, 1],
      color: pedestalSlots.second.color,
      material: pedestalSlots.second.material,
      number: pedestalSlots.second.number
    },
    {
      type: 'model',
      name: 'stove',
      mesh: stove,
      pos: [0.0, 0.90, 0],
      rot: [0, 0.10, 0],
      scale: [1, 1, 1],
      color: pedestalSlots.first.color,
      material: pedestalSlots.first.material,
      number: pedestalSlots.first.number    
    },
    {
      type: 'model',
      name: 'boulder',
      mesh: boulder,
      pos: [3.0, -0.02, 0],
      rot: [0, -0.15, 0],
      scale: [1, 1, 1],
      color: pedestalSlots.third.color,
      material: pedestalSlots.third.material,
      number: pedestalSlots.third.number
    }
  );
}


//-----------------------------------------------------------------------------
// 12. Размер canvas, матрицы камеры и отрисовка
// -----------------------------------------------------------------------------

// resize() подгоняет внутреннее разрешение canvas под его CSS-размер и devicePixelRatio.
// Это нужно, чтобы картинка была чёткой на обычных и HiDPI/Retina-экранах.
// Вызывается в render() каждый кадр: если размер не поменялся, функция почти ничего не делает.
function resize() {
  const dpr = window.devicePixelRatio || 1;

  const w = Math.max(1, Math.floor(canvas.clientWidth * dpr));
  const h = Math.max(1, Math.floor(canvas.clientHeight * dpr));

  if (canvas.width !== w || canvas.height !== h) {
    canvas.width = w;
    canvas.height = h;
  }

  gl.viewport(0, 0, canvas.width, canvas.height);
}


// Управление вращением сцены
// rotationAngle хранит текущий накопленный угол вращения объектов.
// Важно: это НЕ время, а именно сохранённый угол.
// Когда вращение выключено, угол не сбрасывается, поэтому объекты остаются там,
// где были остановлены.
let rotationAngle = 0;

// lastFrameTime хранит время предыдущего кадра.
// Нужно, чтобы считать, сколько секунд прошло между кадрами.
let lastFrameTime = 0;

// rotationSpeed — скорость вращения объектов.
// Чем больше число, тем быстрее вращение.
const rotationSpeed = 0.32;

// updateRotation() обновляет rotationAngle только когда включён чекбокс rotateScene.
// Вызывается один раз за кадр внутри render().
function updateRotation(time) {
  // dt — сколько секунд прошло с прошлого кадра.
  const dt = lastFrameTime === 0 ? 0 : time - lastFrameTime;

  // Запоминаем время текущего кадра для следующего вызова.
  lastFrameTime = time;

  // Если чекбокс включён, увеличиваем накопленный угол.
  // Если чекбокс выключен, rotationAngle НЕ меняется.
  if (settings().rotateScene) {
    rotationAngle += dt * rotationSpeed;
  }
}



// Модельная матрица конкретного объекта: позиция, поворот, масштаб.
// modelMatrix() строит матрицу объекта перед отрисовкой.
// Вызывается в drawObject() для каждого объекта сцены.
function modelMatrix(o, time) {
  // Создаём единичную матрицу объекта.
  const m = mat4.create();

  // Сначала переносим объект в его позицию на сцене.
  mat4.translate(m, m, o.pos);

  // extra — дополнительный угол вращения сцены.
  // Берём его из rotationAngle, а не из time.
  // Поэтому при остановке вращения угол сохраняется.
  const extra = rotationAngle;

  // Поворачиваем объект вокруг X с учётом его собственного o.rot[0].
  mat4.rotateX(m, m, o.rot[0]);

  // Поворачиваем объект вокруг Y:
  // o.rot[1] — начальный поворот объекта,
  // extra — накопленное вращение сцены.
  mat4.rotateY(m, m, o.rot[1] + extra);

  // Поворачиваем объект вокруг Z с учётом его собственного o.rot[2].
  mat4.rotateZ(m, m, o.rot[2]);

  // Масштабируем объект по X/Y/Z.
  mat4.scale(m, m, o.scale);

  // Возвращаем готовую model matrix.
  return m;
}

// Матрица вида — положение условной камеры.
// viewMatrix() задаёт условную камеру.
// В WebGL обычно камера реализуется не отдельным объектом,
// а обратным преобразованием всей сцены.
// Здесь сцена чуть сдвигается вниз и назад, чтобы все объекты попали в кадр.
function viewMatrix() {
  const v = mat4.create();

  mat4.translate(v, v, [0, -0.15, -10.8]);
  mat4.rotateX(v, v, -0.08);

  return v;
}


// отрисовывает один объект сцены.
// Вызывается из render() для каждого объекта из массива objects.
function drawObject(o, view, projection, time) {
  const s = settings();  // Читаем текущие значения ползунков и чекбоксов из HTML.

  const m = modelMatrix(o, time);  // Считаем model matrix: позиция, поворот, масштаб объекта.
  const mv = mat4.create();   // Создаём пустую матрицу model-view.

  mat4.multiply(mv, view, m);  // Объединяем камеру view и матрицу объекта m. Получаем положение объекта относительно камеры.

  const nm = mat3.create();   // Создаём матрицу нормалей для освещения.

  mat3.normalFromMat4(nm, mv);  // Получаем normal matrix из model-view matrix. Она нужна, чтобы нормали правильно работали после поворота/масштаба.

  // Ползунки цвета и материала теперь применяются ко всем объектам сцены:
  // и к кубикам пьедестала, и к загруженным OBJ-моделям сверху.
  // Номера при этом остаются только на пьедесталах.
  const isPedestal = o.type === 'pedestal';

  gl.useProgram(program);  // Говорим WebGL использовать нашу шейдерную программу.

  gl.uniformMatrix4fv(loc.projection, false, projection);  // Передаём projection matrix в vertex shader. Она переводит координаты из 3D в экранную перспективу.
  gl.uniformMatrix4fv(loc.modelView, false, mv);  // Передаём model-view matrix в vertex shader. Она задаёт положение объекта относительно камеры.
  gl.uniformMatrix3fv(loc.normalMatrix, false, nm);  // Передаём normal matrix в vertex shader. Она нужна для корректного расчёта света.

  gl.uniform4fv(loc.baseColor, o.color);  // Передаём базовый цвет объекта в fragment shader.

  gl.uniform1f(loc.colorWeight, s.colorWeight);  // Передаём вклад цвета из ползунка.
  gl.uniform1f(loc.materialWeight, s.materialWeight);  // Передаём вклад материала из ползунка.
  gl.uniform1f(loc.numberWeight, isPedestal ? s.numberWeight : 0.0);  // Передаём вклад номера. Если номера у объекта нет, отправляем 0.

  gl.uniform1i(loc.useNumberTexture, isPedestal ? 1 : 0);  // Сообщаем шейдеру, использовать ли текстуру номера.
  
  // Включаем режим смешивания материал ↔ номер, только если у объекта есть номер и чекбокс включён.
  gl.uniform1i(loc.enableMaterialNumberMix, isPedestal && s.enableMaterialNumberMix ? 1 : 0);   
  gl.uniform1f(loc.materialNumberMix, isPedestal ? s.materialNumberMix : 0.0); // Передаём значение ползунка смешивания материал ↔ номер.
  
  gl.uniform1f(loc.lightPower, s.lightPower);  // Передаём силу света из ползунка.


  // TEXTURE0 — текстура материала.
  gl.activeTexture(gl.TEXTURE0);  // Включаем текстурный слот TEXTURE0.
  gl.bindTexture(gl.TEXTURE_2D, o.material || textures.white);   // Привязываем к TEXTURE0 текстуру материала объекта. Если материала нет, используем белую заглушку.
  gl.uniform1i(loc.materialTexture, 0);  // Сообщаем sampler2D uMaterialTexture, что материал лежит в TEXTURE0.

  // TEXTURE1 — текстура номера.
  gl.activeTexture(gl.TEXTURE1);  // Включаем текстурный слот TEXTURE1.
  gl.bindTexture(gl.TEXTURE_2D, o.number || textures.white);  // Привязываем к TEXTURE1 текстуру номера объекта. Если номера нет, используем белую заглушку.
  gl.uniform1i(loc.numberTexture, 1);  // Сообщаем sampler2D uNumberTexture, что номер лежит в TEXTURE1.


  gl.bindVertexArray(o.mesh.vao);  // Привязываем VAO объекта. В VAO уже записано, какие VBO/IBO использовать.
  gl.drawElements(gl.TRIANGLES, o.mesh.count, o.mesh.indexType, 0);  // Рисуем объект треугольниками по индексам из IBO.
  gl.bindVertexArray(null);  // Отвязываем VAO, чтобы случайно не изменить его дальше.
}



// render() — главный цикл отрисовки сцены.
// Вызывается браузером через requestAnimationFrame().
function render(now) {
  const time = now * 0.001;  // Переводим время из миллисекунд в секунды.

  // Обновляем накопленный угол вращения.
  // Если rotateScene выключен, угол не меняется.
  updateRotation(time);

  resize(); // Подгоняем размер canvas под размер окна и DPR.

  gl.clearColor(0.10, 0.115, 0.15, 1); // Задаём цвет очистки фона.
  gl.clearDepth(1);  // Задаём начальное значение depth-buffer.

  gl.enable(gl.DEPTH_TEST);  // Включаем проверку глубины. Ближние объекты будут перекрывать дальние.
  gl.depthFunc(gl.LEQUAL);   // Разрешаем рисовать пиксель, если он ближе или равен текущему.

  gl.disable(gl.CULL_FACE);  // Отключаем отсечение задних граней. Так будут видны обе стороны треугольников.

  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);   // Очищаем экран и depth-buffer перед новым кадром.

  const projection = mat4.create();   // Создаём projection matrix.

  // Заполняем projection matrix перспективной проекцией.
  mat4.perspective(
    projection,                 // Куда записать матрицу.
    Math.PI / 4,                // Угол обзора камеры.
    canvas.width / canvas.height, // Соотношение сторон canvas.
    0.1,                        // Ближняя плоскость отсечения.
    100                         // Дальняя плоскость отсечения.
  );

  const view = viewMatrix();   // Создаём view matrix — матрицу камеры.

  for (const o of objects) {   // Проходим по всем объектам сцены.
    drawObject(o, view, projection, time);   // Отрисовываем каждый объект отдельно.
  }

  requestAnimationFrame(render);  // Просим браузер вызвать render() на следующем кадре.
}



// -----------------------------------------------------------------------------
// 13. Точка входа
// -----------------------------------------------------------------------------
// main() — точка входа проекта.
// Это самовызывающаяся async-функция: она объявляется и сразу запускается.
// Порядок запуска:
// 1) addPedestals() — сразу добавляет кубики;
// 2) await addModels() — ждёт загрузки OBJ-моделей;
// 3) requestAnimationFrame(render) — запускает бесконечный цикл отрисовки.
(async function main() {
  addPedestals();
  await addModels();
  requestAnimationFrame(render);
})();



/*
================================================================================
КРАТКАЯ ШПАРГАЛКА ДЛЯ ЗАЩИТЫ
================================================================================

1) Где берутся значения ползунков?
В объекте ui хранятся ссылки на input из index.html.
Функция settings() читает их текущие значения и возвращает обычный JS-объект.

2) Где задаётся цвет кубика?
В pedestalSlots у каждого кубика есть color: [r, g, b, a].
Потом в drawObject() он отправляется в шейдер:
  gl.uniform4fv(loc.baseColor, o.color);
В GLSL он принимается как:
  uniform vec4 uBaseColor;

3) Почему цвет — не текстура?
Потому что цвет не загружается из файла PNG/JPG и не читается через texture().
Он передаётся как uniform vec4 uBaseColor и используется как RGB-множитель.
Текстуры же передаются как sampler2D и читаются функцией texture(...).

4) Где загружаются текстуры?
В makeTextureFromUrl().
Сначала создаётся белая 1x1 заглушка, потом image.onload загружает настоящее изображение в GPU.

5) Где текстуры отправляются в шейдер?
В drawObject():
  TEXTURE0 — материал;
  TEXTURE1 — номер.
Затем sampler2D получают номера текстурных слотов через uniform1i.

6) Где смешиваются материал, номер и цвет?
Во fragmentShaderSource, внутри main().
Там читаются:
  materialTexture = texture(uMaterialTexture, vTextureCoord);
  numberTexture   = texture(uNumberTexture, vTextureCoord);
Потом материал тонируется цветом, а номер накладывается по alpha-каналу.

7) Что делает vertex shader?
Он переводит вершины из локальных координат объекта в экранные координаты:
  gl_Position = uProjectionMatrix * uModelViewMatrix * vec4(aVertexPosition, 1.0);
Также передаёт нормаль и UV во fragment shader.

8) Что делает fragment shader?
Он определяет итоговый цвет каждого пикселя:
- читает текстуру материала;
- читает текстуру номера;
- применяет цвет как тонировку;
- смешивает слои;
- добавляет простое диффузное освещение.

9) Что такое UV?
UV — это 2D-координаты на текстуре.
Они показывают, какую часть картинки надо взять для конкретной вершины/пикселя.

10) Что такое VAO/VBO/IBO?
VBO — буфер с данными вершин.
IBO/ELEMENT_ARRAY_BUFFER — буфер индексов треугольников.
VAO — объект, который запоминает, какие VBO подключены к каким атрибутам шейдера.
================================================================================
*/
