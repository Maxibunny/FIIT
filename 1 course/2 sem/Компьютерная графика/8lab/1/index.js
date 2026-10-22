'use strict';

/*
  В браузерном WebGL2 нет настоящих Tessellation Control Shader,
  Tessellation Evaluation Shader и Geometry Shader, которые есть в OpenGL 4.x.
  Поэтому здесь сделан корректный WebGL2-вариант под Live Server:

  ПРОВЕРКА ПО ТРЕБОВАНИЯМ ЗАДАНИЯ:
  1) Исходный логический патч — квадрат 10×10 из 4 вершин.
     Его углы: (-5,0,-5), (5,0,-5), (5,0,5), (-5,0,5).
  2) Отображение сетки с тесселяцией есть: патч разбивается на level × level
     маленьких квадратов, каждый квадрат состоит из 2 треугольников.
  3) Карта высот 256×256 есть: создаётся процедурно в createHeightMapTexture().
  4) Применение карты высот есть: vertex shader читает uHeightMap и смещает
     вершину по оси Y. Это аналог displacement mapping из лекции.
  5) Вращение камеры есть: ЛКМ + движение мыши, колесо мыши, автовращение.
*/

/* ============================================================
   1. Минимальная математика для 3D
   ============================================================

   Я специально не использую import { mat4 } from 'gl-matrix', потому что
   при запуске через обычный Live Server без сборщика такие import часто
   ломаются. Все нужные матрицы написаны здесь.
*/

const Mat4 = {
  create() {
    return new Float32Array([
      1, 0, 0, 0,
      0, 1, 0, 0,
      0, 0, 1, 0,
      0, 0, 0, 1,
    ]);
  },

  perspective(out, fovyRadians, aspect, near, far) {
    const f = 1.0 / Math.tan(fovyRadians / 2.0);
    const nf = 1.0 / (near - far);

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

  lookAt(out, eye, center, up) {
    /*
      Матрица камеры.
      eye    — где стоит камера.
      center — куда смотрит камера.
      up     — направление вверх.
    */
    let x0, x1, x2;
    let y0, y1, y2;
    let z0, z1, z2;

    z0 = eye[0] - center[0];
    z1 = eye[1] - center[1];
    z2 = eye[2] - center[2];

    let len = Math.hypot(z0, z1, z2) || 1;
    z0 /= len;
    z1 /= len;
    z2 /= len;

    x0 = up[1] * z2 - up[2] * z1;
    x1 = up[2] * z0 - up[0] * z2;
    x2 = up[0] * z1 - up[1] * z0;

    len = Math.hypot(x0, x1, x2) || 1;
    x0 /= len;
    x1 /= len;
    x2 /= len;

    y0 = z1 * x2 - z2 * x1;
    y1 = z2 * x0 - z0 * x2;
    y2 = z0 * x1 - z1 * x0;

    out[0] = x0;
    out[1] = y0;
    out[2] = z0;
    out[3] = 0;

    out[4] = x1;
    out[5] = y1;
    out[6] = z1;
    out[7] = 0;

    out[8] = x2;
    out[9] = y2;
    out[10] = z2;
    out[11] = 0;

    out[12] = -(x0 * eye[0] + x1 * eye[1] + x2 * eye[2]);
    out[13] = -(y0 * eye[0] + y1 * eye[1] + y2 * eye[2]);
    out[14] = -(z0 * eye[0] + z1 * eye[1] + z2 * eye[2]);
    out[15] = 1;

    return out;
  },
};

function normalize3(v) {
  const len = Math.hypot(v[0], v[1], v[2]) || 1;
  return [v[0] / len, v[1] / len, v[2] / len];
}


/* ============================================================
   2. Canvas, WebGL2 и элементы интерфейса
   ============================================================ */

const canvas = document.getElementById('glcanvas');
const gl = canvas.getContext('webgl2', { antialias: true });

if (!gl) {
  alert('WebGL2 не поддерживается этим браузером. Попробуй Chrome / Edge.');
  throw new Error('WebGL2 is not supported.');
}

const ui = {
  tessellationLevel: document.getElementById('tessellationLevel'),       // уровень разбиения патча: чем больше, тем плотнее сетка
  heightScale: document.getElementById('heightScale'),                   // множитель высоты: усиливает/уменьшает рельеф из height map
  noiseScale: document.getElementById('noiseScale'),                     // масштаб procedural noise: влияет на частоту холмов

  wireframeToggle: document.getElementById('wireframeToggle'),           // включает линии сетки, чтобы было видно тесселяцию
  basePatchToggle: document.getElementById('basePatchToggle'),           // показывает исходный квадрат 10×10 из 4 углов
  autoRotateToggle: document.getElementById('autoRotateToggle'),         // включает автоматическое вращение камеры

  tessellationLevelValue: document.getElementById('tessellationLevelValue'), // текстовое значение уровня тесселяции в UI
  heightScaleValue: document.getElementById('heightScaleValue'),             // текстовое значение масштаба высоты в UI
  noiseScaleValue: document.getElementById('noiseScaleValue'),               // текстовое значение масштаба шума в UI

  vertexInfo: document.getElementById('vertexInfo'),                     // вывод количества вершин: (level + 1)^2
  triangleInfo: document.getElementById('triangleInfo'),                 // вывод количества треугольников: 2 * level^2
};

function bindSlider(input, output, decimals = 0, onInput = null) {
  const update = () => {
    output.textContent = Number(input.value).toFixed(decimals);
    if (onInput) onInput();
  };

  input.addEventListener('input', update);
  update();
}

let needRebuildHeightMap = false;

bindSlider(ui.tessellationLevel, ui.tessellationLevelValue, 0);
bindSlider(ui.heightScale, ui.heightScaleValue, 2);
bindSlider(ui.noiseScale, ui.noiseScaleValue, 1, () => {
  // Если меняется детализация шума, карту высот нужно пересоздать.
  needRebuildHeightMap = true;
});



/* ============================================================
   3. Шейдеры ландшафта
   ============================================================

   Главная идея лабораторной находится в terrainVertexShaderSource:

   float height = texture(uHeightMap, aTexCoord).r;
   position.y = (height - 0.34) * uHeightScale;

   То есть вершина на GPU берёт высоту из texture2D и поднимается по Y.
*/

const terrainVertexShaderSource = `#version 300 es
/*
  ВЕРШИННЫЙ ШЕЙДЕР ЛАНДШАФТА.

  В WebGL2 стадий TCS/TES нет, поэтому сюда уже приходят вершины
  заранее созданной сетки. Но сама высота берётся на GPU из текстуры,
  то есть displacement выполняется именно в шейдере.
*/
in vec3 aPosition;  // позиция вершины сетки патча в локальных координатах
in vec2 aTexCoord;  // UV-координаты: по ним читаем карту высот 256×256

// Матрицы преобразования: локальные координаты -> мир -> камера -> экран.
uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

// uHeightMap — текстура высот. Красный канал хранит значение высоты 0..1.
// uHeightScale — множитель, который регулируется слайдером «Высота рельефа».
uniform sampler2D uHeightMap;
uniform float uHeightScale;

// Данные, которые пойдут во фрагментный шейдер для цвета и освещения.
out vec3 vWorldPosition;
out vec2 vTexCoord;
out float vHeight;
out vec3 vNormal;

vec3 calculateNormalFromHeightMap(vec2 uv) {
  /*
    Для красивого освещения нормаль считаем по соседним высотам.
    Если этого не сделать, рельеф будет выглядеть плоским.
  */
  vec2 texel = vec2(1.0 / 256.0, 1.0 / 256.0);

  // Высоты соседних пикселей карты высот вокруг текущей UV-точки:
  float hL = texture(uHeightMap, uv - vec2(texel.x, 0.0)).r;  // hL — height Left: высота слева
  float hR = texture(uHeightMap, uv + vec2(texel.x, 0.0)).r;  // hR — height Right: высота справа
  float hD = texture(uHeightMap, uv - vec2(0.0, texel.y)).r;  // hD — height Down: высота снизу
  float hU = texture(uHeightMap, uv + vec2(0.0, texel.y)).r;  // hU — height Up: высота сверху

  // Разница высот по направлениям X и Z нужна для вычисления наклона поверхности:
  float dx = (hL - hR) * uHeightScale; // dx — наклон поверхности по X
  float dz = (hD - hU) * uHeightScale; // dz — наклон поверхности по Z

  // 0.28 — условная вертикальная сила нормали. Можно менять для резкости освещения.
  return normalize(vec3(dx, 0.28, dz));
}

void main() {
  vec3 position = aPosition;

  // height: 0.0 = низко, 1.0 = высоко.
  float height = texture(uHeightMap, aTexCoord).r;

  // -0.34 центрирует ландшафт, чтобы он не весь поднимался вверх.
  position.y = (height - 0.34) * uHeightScale;

  vec4 worldPosition = uModelMatrix * vec4(position, 1.0);

  vWorldPosition = worldPosition.xyz;
  vTexCoord = aTexCoord;
  vHeight = height;
  vNormal = normalize(mat3(uModelMatrix) * calculateNormalFromHeightMap(aTexCoord));

  gl_Position = uProjectionMatrix * uViewMatrix * worldPosition;
}
`;

const terrainFragmentShaderSource = `#version 300 es
precision highp float;
/*
  ФРАГМЕНТНЫЙ ШЕЙДЕР ЛАНДШАФТА.

  Он не меняет геометрию. Его задача — раскрасить уже смещённую поверхность:
  низкие участки становятся водой/землёй, средние — травой, высокие — камнем
  и снегом. Также здесь считается простое освещение: ambient + diffuse + specular.
*/

in vec3 vWorldPosition; // мировая позиция точки поверхности
in vec2 vTexCoord;      // UV нужны для небольшой процедурной вариации цвета
in float vHeight;       // высота из heightmap, пришла из vertex shader
in vec3 vNormal;        // нормаль, вычисленная по соседним высотам

uniform vec3 uLightDirection;
uniform vec3 uCameraPosition;

out vec4 fragColor;

vec3 getTerrainColor(float h) {
  /*
    Цвет ландшафта зависит от высоты.
    Где менять цвета:
    - water, dirt, grass, rock, snow.
  */
  vec3 water = vec3(0.05, 0.17, 0.34);
  vec3 dirt  = vec3(0.36, 0.25, 0.14);
  vec3 grass = vec3(0.13, 0.48, 0.18);
  vec3 rock  = vec3(0.42, 0.42, 0.40);
  vec3 snow  = vec3(0.92, 0.95, 0.98);

  vec3 color = water;
  color = mix(color, dirt,  smoothstep(0.24, 0.35, h));
  color = mix(color, grass, smoothstep(0.34, 0.53, h));
  color = mix(color, rock,  smoothstep(0.58, 0.76, h));
  color = mix(color, snow,  smoothstep(0.80, 0.96, h));
  return color;
}

void main() {
  vec3 N = normalize(vNormal);
  vec3 L = normalize(-uLightDirection);
  vec3 V = normalize(uCameraPosition - vWorldPosition);
  vec3 H = normalize(L + V);

  float diffuse = max(dot(N, L), 0.0);
  float specular = pow(max(dot(N, H), 0.0), 32.0) * 0.22;

  vec3 baseColor = getTerrainColor(vHeight);

  // Маленькая процедурная вариация, чтобы поверхность не была однотонной.
  float variation = sin(vTexCoord.x * 90.0) * sin(vTexCoord.y * 90.0) * 0.025;
  baseColor += variation;

  vec3 ambient = baseColor * 0.30;
  vec3 direct = baseColor * diffuse * 0.92;
  vec3 highlight = vec3(1.0, 0.95, 0.78) * specular;

  fragColor = vec4(ambient + direct + highlight, 1.0);
}
`;


/* ============================================================
   4. Шейдер сетки wireframe
   ============================================================

   WebGL не умеет нормально рисовать polygon mode как OpenGL,
   поэтому сетка рисуется вторым проходом через gl.LINES.
*/

const lineVertexShaderSource = `#version 300 es
/*
  ВЕРШИННЫЙ ШЕЙДЕР ДЛЯ ЛИНИЙ СЕТКИ.

  Исходный квадратный патч действительно разбит на множество маленьких
  треугольников. В WebGL нет glPolygonMode(GL_LINE), поэтому wireframe
  рисуется отдельными индексами через gl.LINES.
*/
in vec3 aPosition;
in vec2 aTexCoord;

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

uniform sampler2D uHeightMap;
uniform float uHeightScale;
uniform float uUseHeight;

void main() {
  vec3 position = aPosition;

  if (uUseHeight > 0.5) {
    float height = texture(uHeightMap, aTexCoord).r;
    // +0.018 слегка поднимает линии над поверхностью, чтобы не было мерцания z-fighting.
    position.y = (height - 0.34) * uHeightScale + 0.018;
  } else {
    // Исходный патч показываем чуть ниже поверхности.
    position.y = -0.50;
  }

  gl_Position = uProjectionMatrix * uViewMatrix * uModelMatrix * vec4(position, 1.0);
}
`;

const lineFragmentShaderSource = `#version 300 es
precision highp float;

uniform vec4 uLineColor;
out vec4 fragColor;

void main() {
  fragColor = uLineColor;
}
`;


/* ============================================================
   5. Компиляция шейдеров
   ============================================================ */

function compileShader(type, source) {
  const shader = gl.createShader(type);
  gl.shaderSource(shader, source);
  gl.compileShader(shader);

  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    const info = gl.getShaderInfoLog(shader);
    gl.deleteShader(shader);
    console.error(source);
    throw new Error(`Ошибка компиляции шейдера:\n${info}`);
  }

  return shader;
}

function createProgram(vertexSource, fragmentSource) {
  const vertexShader = compileShader(gl.VERTEX_SHADER, vertexSource);
  const fragmentShader = compileShader(gl.FRAGMENT_SHADER, fragmentSource);

  const program = gl.createProgram();
  gl.attachShader(program, vertexShader);
  gl.attachShader(program, fragmentShader);
  gl.linkProgram(program);

  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
    const info = gl.getProgramInfoLog(program);
    gl.deleteProgram(program);
    throw new Error(`Ошибка линковки программы:\n${info}`);
  }

  return program;
}

const terrainProgram = createProgram(terrainVertexShaderSource, terrainFragmentShaderSource);
const lineProgram = createProgram(lineVertexShaderSource, lineFragmentShaderSource);


// terrainLocations — ссылки на переменные основного shader program,
// который рисует сам ландшафт с высотами, освещением и цветом.
const terrainLocations = {
  position: gl.getAttribLocation(terrainProgram, 'aPosition'),              // aPosition — координаты вершины ландшафта
  texCoord: gl.getAttribLocation(terrainProgram, 'aTexCoord'),              // aTexCoord — UV-координаты для чтения карты высот

  projectionMatrix: gl.getUniformLocation(terrainProgram, 'uProjectionMatrix'), // uProjectionMatrix — матрица перспективной проекции камеры
  viewMatrix: gl.getUniformLocation(terrainProgram, 'uViewMatrix'),             // uViewMatrix — матрица вида, задаёт положение и поворот камеры
  modelMatrix: gl.getUniformLocation(terrainProgram, 'uModelMatrix'),           // uModelMatrix — матрица модели, задаёт положение объекта в сцене

  heightMap: gl.getUniformLocation(terrainProgram, 'uHeightMap'),           // uHeightMap — текстура карты высот
  heightScale: gl.getUniformLocation(terrainProgram, 'uHeightScale'),       // uHeightScale — сила смещения вершин по высоте
  lightDirection: gl.getUniformLocation(terrainProgram, 'uLightDirection'), // uLightDirection — направление света для расчёта освещения
  cameraPosition: gl.getUniformLocation(terrainProgram, 'uCameraPosition'), // uCameraPosition — позиция камеры, нужна для эффектов/LOD/освещения
};

// lineLocations — ссылки на переменные shader program,
// который рисует линии: сетку ландшафта, wireframe или нормали.
const lineLocations = {
  position: gl.getAttribLocation(lineProgram, 'aPosition'),                 // aPosition — координаты вершины линии
  texCoord: gl.getAttribLocation(lineProgram, 'aTexCoord'),                 // aTexCoord — UV-координаты, нужны если линию тоже надо поднять по height map

  projectionMatrix: gl.getUniformLocation(lineProgram, 'uProjectionMatrix'), // uProjectionMatrix — матрица перспективной проекции камеры
  viewMatrix: gl.getUniformLocation(lineProgram, 'uViewMatrix'),             // uViewMatrix — матрица вида камеры
  modelMatrix: gl.getUniformLocation(lineProgram, 'uModelMatrix'),           // uModelMatrix — матрица положения объекта в сцене

  heightMap: gl.getUniformLocation(lineProgram, 'uHeightMap'),              // uHeightMap — карта высот для поднятия линий вместе с рельефом
  heightScale: gl.getUniformLocation(lineProgram, 'uHeightScale'),          // uHeightScale — масштаб высоты для линий
  useHeight: gl.getUniformLocation(lineProgram, 'uUseHeight'),              // uUseHeight — флаг: применять карту высот к линиям или нет
  lineColor: gl.getUniformLocation(lineProgram, 'uLineColor'),              // uLineColor — цвет линий
};


/* ============================================================
   6. Procedural height map 256×256
   ============================================================

   Карта высот создаётся без внешних картинок, поэтому лабораторная
   запускается через Live Server без CORS-проблем.
*/

// randomHash — псевдослучайное число для точки сетки (x, y).
// Нужно, чтобы у каждой целочисленной точки шума было своё значение высоты.
function randomHash(x, y) {
  const value = Math.sin(x * 127.1 + y * 311.7) * 43758.5453123; // value — псевдослучайное дробное значение на основе координат
  return value - Math.floor(value); // возвращаем только дробную часть: число от 0 до 1
}

// smoothstep01 — сглаживающая функция.
// Делает переход между значениями шума плавным, без резких ступенек.
function smoothstep01(t) {
  return t * t * (3.0 - 2.0 * t); // t — доля перехода от 0 до 1
}

// valueNoise — двумерный value noise.
// Берём 4 случайных значения в углах клетки и плавно смешиваем их.
function valueNoise(x, y) {
  const x0 = Math.floor(x); // x0 — левая целочисленная граница клетки
  const y0 = Math.floor(y); // y0 — нижняя целочисленная граница клетки
  const x1 = x0 + 1;        // x1 — правая граница клетки
  const y1 = y0 + 1;        // y1 — верхняя граница клетки

  const sx = smoothstep01(x - x0); // sx — плавный коэффициент смешивания по X
  const sy = smoothstep01(y - y0); // sy — плавный коэффициент смешивания по Y

  const n00 = randomHash(x0, y0); // n00 — шум в левом нижнем углу клетки
  const n10 = randomHash(x1, y0); // n10 — шум в правом нижнем углу клетки
  const n01 = randomHash(x0, y1); // n01 — шум в левом верхнем углу клетки
  const n11 = randomHash(x1, y1); // n11 — шум в правом верхнем углу клетки

  const ix0 = n00 * (1.0 - sx) + n10 * sx; // ix0 — смешивание нижних углов по X
  const ix1 = n01 * (1.0 - sx) + n11 * sx; // ix1 — смешивание верхних углов по X

  return ix0 * (1.0 - sy) + ix1 * sy; // итоговое смешивание по Y, получаем высоту в точке
}

// fractalNoise — фрактальный шум.
// Складывает несколько слоёв valueNoise: крупные формы + мелкие детали.
function fractalNoise(x, y) {
  let amplitude = 1.0; // amplitude — сила текущего слоя шума
  let frequency = 1.0; // frequency — частота текущего слоя, отвечает за размер деталей
  let sum = 0.0;       // sum — накопленная сумма всех слоёв шума
  let maxSum = 0.0;    // maxSum — сумма амплитуд, нужна для нормализации результата

  // Октавы — слои шума. Каждая следующая октава мельче и слабее предыдущей.
  for (let octave = 0; octave < 6; octave++) {
    sum += valueNoise(x * frequency, y * frequency) * amplitude; // добавляем текущий слой шума
    maxSum += amplitude;                                         // запоминаем общий вес слоёв

    amplitude *= 0.5; // каждый следующий слой влияет слабее
    frequency *= 2.0; // каждый следующий слой имеет более мелкие детали
  }

  return sum / maxSum; // нормализуем результат примерно в диапазон 0..1
}

let heightMapTexture = null;

// createHeightMapTexture — создаёт procedural height map и загружает её в WebGL как текстуру.
function createHeightMapTexture() {
  /*
    HEIGHT MAP

    Карта высот — это чёрно-белая текстура 256×256.
    Каждый пиксель хранит высоту:
    - чёрный цвет ближе к 0 — низкая точка;
    - белый цвет ближе к 255 — высокая точка.

    В shader карта читается так:
    texture(uHeightMap, uv).r

    Берём канал .r, потому что текстура чёрно-белая:
    R = G = B = высота.
  */

  const size = 256;                               // size — размер карты высот: 256×256 пикселей
  const noiseScale = Number(ui.noiseScale.value); // noiseScale — масштаб шума: чем больше, тем чаще меняется рельеф

  const heightCanvas = document.createElement('canvas'); // heightCanvas — временный canvas, на котором рисуем карту высот
  heightCanvas.width = size;                            // ширина canvas равна размеру карты
  heightCanvas.height = size;                           // высота canvas равна размеру карты

  const ctx = heightCanvas.getContext('2d');             // ctx — 2D-контекст canvas для работы с пикселями
  const imageData = ctx.createImageData(size, size);     // imageData — массив RGBA-пикселей будущей карты высот

  // Проходим по каждому пикселю карты высот.
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const u = x / (size - 1); // u — горизонтальная UV-координата пикселя в диапазоне 0..1
      const v = y / (size - 1); // v — вертикальная UV-координата пикселя в диапазоне 0..1

      // h — высота текущего пикселя.
      // fractalNoise даёт плавные случайные неровности, похожие на природный рельеф.
      let h = fractalNoise(u * noiseScale, v * noiseScale);

      // hill1, hill2, hill3 — искусственные крупные холмы.
      // Они добавляются к шуму, чтобы ландшафт имел выраженную форму, а не только мелкие неровности.
      const hill1 = Math.exp(-((u - 0.28) ** 2 + (v - 0.34) ** 2) * 18.0); // hill1 — первый холм
      const hill2 = Math.exp(-((u - 0.68) ** 2 + (v - 0.62) ** 2) * 26.0); // hill2 — второй холм
      const hill3 = Math.exp(-((u - 0.52) ** 2 + (v - 0.22) ** 2) * 38.0); // hill3 — третий холм

      // Смешиваем фрактальный шум и холмы.
      // 0.62, 0.22, 0.20, 0.14 — веса: показывают, насколько сильно каждый слой влияет на итоговую высоту.
      h = h * 0.62 + hill1 * 0.22 + hill2 * 0.20 + hill3 * 0.14;

      // Усиливаем контраст высот: горы становятся выразительнее.
      h = Math.pow(h, 1.25);

      // Ограничиваем высоту диапазоном 0..1, чтобы значение корректно записалось в цвет пикселя.
      h = Math.max(0, Math.min(1, h));

      const value = Math.floor(h * 255); // value — высота, переведённая из диапазона 0..1 в цвет 0..255
      const index = (y * size + x) * 4;  // index — позиция текущего пикселя в массиве RGBA

      imageData.data[index + 0] = value; // R — красный канал, хранит высоту
      imageData.data[index + 1] = value; // G — зелёный канал, дублирует высоту
      imageData.data[index + 2] = value; // B — синий канал, дублирует высоту
      imageData.data[index + 3] = 255;   // A — прозрачность, 255 значит полностью непрозрачный пиксель
    }
  }

  ctx.putImageData(imageData, 0, 0); // записываем рассчитанные пиксели на canvas

  const texture = gl.createTexture();              // texture — WebGL-текстура, в которую загрузим карту высот
  gl.bindTexture(gl.TEXTURE_2D, texture);          // делаем texture текущей активной 2D-текстурой
  gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);   // не переворачиваем изображение по Y при загрузке

  // Загружаем canvas с картой высот в видеопамять как 2D-текстуру.
  gl.texImage2D(
    gl.TEXTURE_2D,
    0,
    gl.RGBA,
    gl.RGBA,
    gl.UNSIGNED_BYTE,
    heightCanvas
  );

  // LINEAR — сглаживает чтение между соседними пикселями карты высот.
  // Благодаря этому поверхность получается плавнее.
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); // фильтр при уменьшении текстуры
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR); // фильтр при увеличении текстуры

  // CLAMP_TO_EDGE — запрещает повтор текстуры за границами 0..1.
  // Это важно, чтобы по краям карты высот не появлялись лишние скачки.
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); // поведение текстуры по горизонтали U/S
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE); // поведение текстуры по вертикали V/T

  gl.bindTexture(gl.TEXTURE_2D, null); // отвязываем текстуру, чтобы случайно не изменить её дальше

  return texture; // возвращаем готовую карту высот как WebGL-текстуру
}

// rebuildHeightMapIfNeeded — пересоздаёт карту высот только тогда, когда это действительно нужно.
function rebuildHeightMapIfNeeded() {
  if (!heightMapTexture || needRebuildHeightMap) { // если текстуры ещё нет или пользователь изменил параметры шума
    if (heightMapTexture) {
      gl.deleteTexture(heightMapTexture); // удаляем старую текстуру из видеопамяти, чтобы не было утечки памяти
    }

    heightMapTexture = createHeightMapTexture(); // создаём новую карту высот
    needRebuildHeightMap = false;                // сбрасываем флаг: пересоздание уже выполнено
  }
}


/* ============================================================
   7. Создание тесселированной сетки патча 10×10
   ============================================================

   Исходный патч из 4 вершин логически такой:
   (-5, 0, -5), (5, 0, -5), (5, 0, 5), (-5, 0, 5)

   Слайдер tessellationLevel разбивает этот квадрат на много маленьких
   квадратиков, каждый из которых рисуется как два треугольника.
*/

let terrainMesh = null;
let lastTessellationLevel = -1;

function createTessellatedPatchGeometry(tessellationLevel) {
  /*
    Здесь создаётся сетка для одного квадратного патча.

    В терминах лабораторной исходные данные — это патч 10×10 из 4 вершин.
    В WebGL2 нет аппаратного тесселятора, поэтому функция ниже программно
    строит результат разбиения: (level + 1)² вершин и 2 × level² треугольников.

    Формулы:
    - количество вершин сетки = (level + 1) * (level + 1);
    - количество треугольников = 2 * level * level.
  */

  // Где менять размер исходного патча: здесь.
  const patchSize = 10.0;               // размер исходного квадратного патча по X и Z: 10×10
  const halfSize = patchSize / 2.0;     // половина размера: нужна, чтобы центр патча был в (0,0,0)

  const positions = [];                 // координаты вершин сетки: x, y, z
  const texcoords = [];                 // UV-координаты вершин: u, v для чтения height map
  const triangleIndices = [];           // индексы треугольников для gl.TRIANGLES
  const lineIndices = [];               // индексы линий внутренней сетки для wireframe
  const basePatchLineIndices = [];      // индексы 4 сторон исходного патча 10×10

  for (let z = 0; z <= tessellationLevel; z++) {
    for (let x = 0; x <= tessellationLevel; x++) {
      const u = x / tessellationLevel; // параметр внутри патча по X: 0 слева, 1 справа
      const v = z / tessellationLevel; // параметр внутри патча по Z: 0 снизу, 1 сверху

      const px = -halfSize + u * patchSize; // переводим u в мировую X-координату патча
      const py = 0.0;                       // изначально сетка плоская; высота добавится в shader
      const pz = -halfSize + v * patchSize; // переводим v в мировую Z-координату патча

      positions.push(px, py, pz);
      texcoords.push(u, v);
    }
  }

  for (let z = 0; z < tessellationLevel; z++) {
    for (let x = 0; x < tessellationLevel; x++) {
      const row = tessellationLevel + 1;

      const i0 = z * row + x;
      const i1 = z * row + x + 1;
      const i2 = (z + 1) * row + x;
      const i3 = (z + 1) * row + x + 1;

      // Два треугольника одного квадрата.
      triangleIndices.push(i0, i2, i1);
      triangleIndices.push(i1, i2, i3);

      // Линии сетки.
      lineIndices.push(i0, i1);
      lineIndices.push(i0, i2);

      if (x === tessellationLevel - 1) lineIndices.push(i1, i3);
      if (z === tessellationLevel - 1) lineIndices.push(i2, i3);
    }
  }

  // Линии исходного патча 10×10 из 4 углов.
  const row = tessellationLevel + 1;
  const bottomLeft = 0;
  const bottomRight = tessellationLevel;
  const topLeft = tessellationLevel * row;
  const topRight = tessellationLevel * row + tessellationLevel;

  basePatchLineIndices.push(
    bottomLeft, bottomRight,
    bottomRight, topRight,
    topRight, topLeft,
    topLeft, bottomLeft
  );

  return { positions, texcoords, triangleIndices, lineIndices, basePatchLineIndices };
}

function deleteTerrainMesh(mesh) {
  if (!mesh) return;

  gl.deleteVertexArray(mesh.terrainVao);
  gl.deleteVertexArray(mesh.wireVao);
  gl.deleteVertexArray(mesh.basePatchVao);

  gl.deleteBuffer(mesh.positionBuffer);
  gl.deleteBuffer(mesh.texcoordBuffer);
  gl.deleteBuffer(mesh.triangleIndexBuffer);
  gl.deleteBuffer(mesh.lineIndexBuffer);
  gl.deleteBuffer(mesh.basePatchIndexBuffer);
}

function createTerrainMesh(tessellationLevel) {
  const geometry = createTessellatedPatchGeometry(tessellationLevel);

  const positionBuffer = gl.createBuffer();
  const texcoordBuffer = gl.createBuffer();
  const triangleIndexBuffer = gl.createBuffer();
  const lineIndexBuffer = gl.createBuffer();
  const basePatchIndexBuffer = gl.createBuffer();

  const IndexArrayType = geometry.positions.length / 3 > 65535 ? Uint32Array : Uint16Array;
  const indexType = IndexArrayType === Uint32Array ? gl.UNSIGNED_INT : gl.UNSIGNED_SHORT;

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(geometry.positions), gl.STATIC_DRAW);

  gl.bindBuffer(gl.ARRAY_BUFFER, texcoordBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(geometry.texcoords), gl.STATIC_DRAW);

  // VAO для залитого ландшафта.
  const terrainVao = gl.createVertexArray();
  gl.bindVertexArray(terrainVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.vertexAttribPointer(terrainLocations.position, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(terrainLocations.position);

  gl.bindBuffer(gl.ARRAY_BUFFER, texcoordBuffer);
  gl.vertexAttribPointer(terrainLocations.texCoord, 2, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(terrainLocations.texCoord);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, triangleIndexBuffer);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new IndexArrayType(geometry.triangleIndices), gl.STATIC_DRAW);

  // VAO для wireframe.
  const wireVao = gl.createVertexArray();
  gl.bindVertexArray(wireVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.vertexAttribPointer(lineLocations.position, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(lineLocations.position);

  gl.bindBuffer(gl.ARRAY_BUFFER, texcoordBuffer);
  gl.vertexAttribPointer(lineLocations.texCoord, 2, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(lineLocations.texCoord);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, lineIndexBuffer);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new IndexArrayType(geometry.lineIndices), gl.STATIC_DRAW);

  // VAO для исходного патча 4 вершины / 4 стороны.
  const basePatchVao = gl.createVertexArray();
  gl.bindVertexArray(basePatchVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.vertexAttribPointer(lineLocations.position, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(lineLocations.position);

  gl.bindBuffer(gl.ARRAY_BUFFER, texcoordBuffer);
  gl.vertexAttribPointer(lineLocations.texCoord, 2, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(lineLocations.texCoord);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, basePatchIndexBuffer);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new IndexArrayType(geometry.basePatchLineIndices), gl.STATIC_DRAW);

  gl.bindVertexArray(null);

  return {
    terrainVao,
    wireVao,
    basePatchVao,
    positionBuffer,
    texcoordBuffer,
    triangleIndexBuffer,
    lineIndexBuffer,
    basePatchIndexBuffer,
    triangleIndexCount: geometry.triangleIndices.length,
    lineIndexCount: geometry.lineIndices.length,
    basePatchIndexCount: geometry.basePatchLineIndices.length,
    indexType,
    vertexCount: geometry.positions.length / 3,
    triangleCount: geometry.triangleIndices.length / 3,
  };
}

function updateTerrainMeshIfNeeded() {
  const tessellationLevel = Number(ui.tessellationLevel.value);

  if (tessellationLevel === lastTessellationLevel) {
    return;
  }

  deleteTerrainMesh(terrainMesh);
  terrainMesh = createTerrainMesh(tessellationLevel);
  lastTessellationLevel = tessellationLevel;

  ui.vertexInfo.textContent = String(terrainMesh.vertexCount);
  ui.triangleInfo.textContent = String(terrainMesh.triangleCount);
}

/* ============================================================
   8. Камера
   ============================================================

   Где менять стартовый ракурс:
   - camera.yaw
   - camera.pitch
   - camera.distance
*/

const camera = {
  yaw: -0.68,       // горизонтальный угол поворота камеры вокруг ландшафта
  pitch: -0.58,     // вертикальный наклон камеры; ограничивается, чтобы камера не переворачивалась
  distance: 13.5,   // расстояние камеры до центра патча; колесо мыши приближает/отдаляет
};

let isDragging = false;
let lastMouseX = 0;
let lastMouseY = 0;

canvas.addEventListener('mousedown', (event) => {
  isDragging = true;
  lastMouseX = event.clientX;
  lastMouseY = event.clientY;
});

window.addEventListener('mouseup', () => {
  isDragging = false;
});

window.addEventListener('mousemove', (event) => {
  if (!isDragging) return;

  const dx = event.clientX - lastMouseX;
  const dy = event.clientY - lastMouseY;

  lastMouseX = event.clientX;
  lastMouseY = event.clientY;

  camera.yaw += dx * 0.008;
  camera.pitch += dy * 0.008;
  camera.pitch = Math.max(-1.35, Math.min(-0.08, camera.pitch));
});

canvas.addEventListener('wheel', (event) => {
  event.preventDefault();
  camera.distance += event.deltaY * 0.018;
  camera.distance = Math.max(6.0, Math.min(26.0, camera.distance));
}, { passive: false });

function createCamera(timeSeconds) {
  const yaw = ui.autoRotateToggle.checked ? camera.yaw + timeSeconds * 0.22 : camera.yaw;
  const pitch = camera.pitch;
  const distance = camera.distance;

  const eyeX = Math.sin(yaw) * Math.cos(pitch) * distance;
  const eyeY = Math.sin(-pitch) * distance;
  const eyeZ = Math.cos(yaw) * Math.cos(pitch) * distance;

  const eye = [eyeX, eyeY, eyeZ];
  const center = [0, 0, 0];
  const up = [0, 1, 0];

  const viewMatrix = Mat4.create();
  Mat4.lookAt(viewMatrix, eye, center, up);

  return { viewMatrix, cameraPosition: eye };
}

/* ============================================================
   9. Рендеринг
   ============================================================ */

function resizeCanvasToDisplaySize() {
  const dpr = window.devicePixelRatio || 1;
  const width = Math.max(1, Math.floor(canvas.clientWidth * dpr));
  const height = Math.max(1, Math.floor(canvas.clientHeight * dpr));

  if (canvas.width !== width || canvas.height !== height) {
    canvas.width = width;
    canvas.height = height;
  }
}

function bindCommonLineUniforms(projectionMatrix, viewMatrix, useHeight, color) {
  const modelMatrix = Mat4.create();

  gl.useProgram(lineProgram);
  gl.uniformMatrix4fv(lineLocations.projectionMatrix, false, projectionMatrix);
  gl.uniformMatrix4fv(lineLocations.viewMatrix, false, viewMatrix);
  gl.uniformMatrix4fv(lineLocations.modelMatrix, false, modelMatrix);
  gl.uniform1f(lineLocations.heightScale, Number(ui.heightScale.value));
  gl.uniform1f(lineLocations.useHeight, useHeight ? 1.0 : 0.0);
  gl.uniform4fv(lineLocations.lineColor, color);

  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, heightMapTexture);
  gl.uniform1i(lineLocations.heightMap, 0);
}

function drawTerrain(projectionMatrix, viewMatrix, cameraPosition) {
  /*
    Основной проход рендеринга: рисуем залитый ландшафт треугольниками.
    В этот момент включается terrainProgram, а значит работают:
    - terrainVertexShaderSource: высота по карте высот;
    - terrainFragmentShaderSource: цвет и освещение.
  */
  const modelMatrix = Mat4.create();

  gl.useProgram(terrainProgram);

  gl.uniformMatrix4fv(terrainLocations.projectionMatrix, false, projectionMatrix);
  gl.uniformMatrix4fv(terrainLocations.viewMatrix, false, viewMatrix);
  gl.uniformMatrix4fv(terrainLocations.modelMatrix, false, modelMatrix);
  gl.uniform1f(terrainLocations.heightScale, Number(ui.heightScale.value));
  gl.uniform3fv(terrainLocations.lightDirection, normalize3([-0.35, -0.9, -0.45]));
  gl.uniform3fv(terrainLocations.cameraPosition, cameraPosition);

  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, heightMapTexture);
  gl.uniform1i(terrainLocations.heightMap, 0);

  gl.bindVertexArray(terrainMesh.terrainVao);
  gl.drawElements(gl.TRIANGLES, terrainMesh.triangleIndexCount, terrainMesh.indexType, 0);
  gl.bindVertexArray(null);
}

function drawWireframe(projectionMatrix, viewMatrix) {
  /*
    Второй проход рендеринга: поверх ландшафта рисуем линии.
    Галочка «Показать сетку» показывает результат тесселяции.
    Галочка «Показать исходный патч» показывает 4-вершинную рамку 10×10.
  */
  gl.enable(gl.BLEND);
  gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);

  if (ui.wireframeToggle.checked) {
    bindCommonLineUniforms(projectionMatrix, viewMatrix, true, [0.01, 0.04, 0.06, 0.50]);
    gl.bindVertexArray(terrainMesh.wireVao);
    gl.drawElements(gl.LINES, terrainMesh.lineIndexCount, terrainMesh.indexType, 0);
    gl.bindVertexArray(null);
  }

  if (ui.basePatchToggle.checked) {
    // Исходный патч показываем яркой рамкой ниже поверхности.
    bindCommonLineUniforms(projectionMatrix, viewMatrix, false, [1.0, 0.75, 0.15, 0.95]);
    gl.bindVertexArray(terrainMesh.basePatchVao);
    gl.drawElements(gl.LINES, terrainMesh.basePatchIndexCount, terrainMesh.indexType, 0);
    gl.bindVertexArray(null);
  }

  gl.disable(gl.BLEND);
}

function render(now) {
  const timeSeconds = now * 0.001;

  resizeCanvasToDisplaySize();
  rebuildHeightMapIfNeeded();
  updateTerrainMeshIfNeeded();

  gl.viewport(0, 0, canvas.width, canvas.height);

  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);

  // CULL_FACE выключен, чтобы поверхность была видна при любом порядке индексов.
  gl.disable(gl.CULL_FACE);

  gl.clearColor(0.045, 0.060, 0.085, 1.0);
  gl.clearDepth(1.0);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  const projectionMatrix = Mat4.create();
  Mat4.perspective(
    projectionMatrix,
    (45.0 * Math.PI) / 180.0,
    canvas.width / canvas.height,
    0.1,
    100.0
  );

  const { viewMatrix, cameraPosition } = createCamera(timeSeconds);

  drawTerrain(projectionMatrix, viewMatrix, cameraPosition);
  drawWireframe(projectionMatrix, viewMatrix);

  requestAnimationFrame(render);
}

/* ============================================================
   10. Старт
   ============================================================ */

rebuildHeightMapIfNeeded();
updateTerrainMeshIfNeeded();
requestAnimationFrame(render);
