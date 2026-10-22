'use strict';

/*
  КАРТА СООТВЕТСТВИЯ ТРЕБОВАНИЯМ
  ------------------------------------------------------------
  - Патч 10x10 из 4 вершин: basePatchVertices, PATCH_SIZE.
  - Центр патча средним арифметическим: calculatePatchCenter().
  - Позиция камеры: createViewMatrix() возвращает cameraPosition; она используется
    в calculateAdaptiveTessellationLevel() и передаётся в shader как uCameraPosition.
  - Формула max(1, maxLevel / distance): calculateAdaptiveTessellationLevel().
  - Видимое изменение детализации: wireframeToggle + колесо мыши.
  - Плавность: roundToEven() как WebGL2-имитация идеи fractional_even_spacing.
  - Карта высот 256x256: HEIGHT_MAP_SIZE и createHeightMapTexture().
  - Смещение вершин по высоте: terrainVertexShaderSource, строка position.y = ...
  - Отсутствие швов: в этой версии используется один цельный патч, поэтому границ
    между разными патчами нет. Если делать несколько патчей, нужно синхронизировать
    уровни тесселяции на общих рёбрах.

  Что менять чаще всего:
  - PATCH_SIZE — размер исходного патча;
  - HEIGHT_MAP_SIZE — размер карты высот;
  - calculateAdaptiveTessellationLevel() — формула LOD;
  - createHeightMapTexture() — форма гор/рельефа;
  - camera — стартовый угол и дистанция камеры;
  - getTerrainColor() в fragment shader — цвета воды/травы/камня/снега.
*/

/* =========================================================
   1. МИНИМАЛЬНАЯ МАТЕМАТИКА
   =========================================================
   Тут специально нет import gl-matrix.
   Так проект запускается через Live Server без сборщика и node_modules.
*/

const mat4 = {
  create() {
    return new Float32Array([
      1, 0, 0, 0,
      0, 1, 0, 0,
      0, 0, 1, 0,
      0, 0, 0, 1,
    ]);
  },

  identity(out) {
    out[0] = 1; out[1] = 0; out[2] = 0; out[3] = 0;
    out[4] = 0; out[5] = 1; out[6] = 0; out[7] = 0;
    out[8] = 0; out[9] = 0; out[10] = 1; out[11] = 0;
    out[12] = 0; out[13] = 0; out[14] = 0; out[15] = 1;
    return out;
  },

  perspective(out, fovy, aspect, near, far) {
    // Матрица перспективы: создаёт обычную 3D-камеру.
    // Где менять угол обзора: в render() параметр Math.PI / 4.
    const f = 1.0 / Math.tan(fovy / 2);
    const nf = 1 / (near - far);

    out[0] = f / aspect; out[1] = 0; out[2] = 0; out[3] = 0;
    out[4] = 0; out[5] = f; out[6] = 0; out[7] = 0;
    out[8] = 0; out[9] = 0; out[10] = (far + near) * nf; out[11] = -1;
    out[12] = 0; out[13] = 0; out[14] = 2 * far * near * nf; out[15] = 0;
    return out;
  },

  lookAt(out, eye, center, up) {
    // Матрица вида: направляет камеру из позиции eye в точку center.
    let zx = eye[0] - center[0];
    let zy = eye[1] - center[1];
    let zz = eye[2] - center[2];

    let len = Math.hypot(zx, zy, zz) || 1;
    zx /= len; zy /= len; zz /= len;

    let xx = up[1] * zz - up[2] * zy;
    let xy = up[2] * zx - up[0] * zz;
    let xz = up[0] * zy - up[1] * zx;

    len = Math.hypot(xx, xy, xz) || 1;
    xx /= len; xy /= len; xz /= len;

    const yx = zy * xz - zz * xy;
    const yy = zz * xx - zx * xz;
    const yz = zx * xy - zy * xx;

    out[0] = xx; out[1] = yx; out[2] = zx; out[3] = 0;
    out[4] = xy; out[5] = yy; out[6] = zy; out[7] = 0;
    out[8] = xz; out[9] = yz; out[10] = zz; out[11] = 0;
    out[12] = -(xx * eye[0] + xy * eye[1] + xz * eye[2]);
    out[13] = -(yx * eye[0] + yy * eye[1] + yz * eye[2]);
    out[14] = -(zx * eye[0] + zy * eye[1] + zz * eye[2]);
    out[15] = 1;
    return out;
  },
};

/* =========================================================
   2. CANVAS И WEBGL2
   ========================================================= */

const canvas = document.getElementById('glcanvas');
const gl = canvas.getContext('webgl2', { antialias: true });

if (!gl) {
  alert('WebGL2 не поддерживается этим браузером. Попробуй Chrome / Edge.');
  throw new Error('WebGL2 не поддерживается.');
}

/* =========================================================
   3. UI
   ========================================================= */

const ui = {
  maxTessellationLevel: document.getElementById('maxTessellationLevel'),
  heightScale: document.getElementById('heightScale'),
  wireframeToggle: document.getElementById('wireframeToggle'),
  autoRotateToggle: document.getElementById('autoRotateToggle'),

  maxTessellationLevelValue: document.getElementById('maxTessellationLevelValue'),
  heightScaleValue: document.getElementById('heightScaleValue'),

  distanceInfo: document.getElementById('distanceInfo'),
  lodInfo: document.getElementById('lodInfo'),
  verticesInfo: document.getElementById('verticesInfo'),
  trianglesInfo: document.getElementById('trianglesInfo'),
};

function bindSlider(input, output, decimals) {
  // Обновляет цифру справа от слайдера.
  // Если поменяешь id слайдера в HTML, нужно поменять его и в объекте ui выше.
  const update = () => {
    output.textContent = Number(input.value).toFixed(decimals);
  };

  input.addEventListener('input', update);
  update();
}

bindSlider(ui.maxTessellationLevel, ui.maxTessellationLevelValue, 0);
bindSlider(ui.heightScale, ui.heightScaleValue, 2);

/* =========================================================
   4. НАСТРОЙКИ ЛАНДШАФТА
   ========================================================= */

// Размер исходного патча из задания.
// Сейчас это квадрат 10x10: координаты от -5 до +5.
const PATCH_SIZE = 10.0;
const PATCH_HALF_SIZE = PATCH_SIZE / 2.0;

// Карта высот по условию — 256x256.
// Если меняем размер, меняй здесь и texel в shader.
const HEIGHT_MAP_SIZE = 256;

// Исходные 4 вершины патча.
// Это логический патч, от которого считается центр для LOD.
const basePatchVertices = [
  [-PATCH_HALF_SIZE, 0.0, -PATCH_HALF_SIZE],
  [PATCH_HALF_SIZE, 0.0, -PATCH_HALF_SIZE],
  [PATCH_HALF_SIZE, 0.0, PATCH_HALF_SIZE],
  [-PATCH_HALF_SIZE, 0.0, PATCH_HALF_SIZE],
];

function calculatePatchCenter(vertices) {
  // Центр патча = среднее арифметическое всех вершин.
  // Это прямо соответствует условию лабораторной про центр патча.
  const center = [0, 0, 0];

  for (const vertex of vertices) {
    center[0] += vertex[0];
    center[1] += vertex[1];
    center[2] += vertex[2];
  }

  center[0] /= vertices.length;
  center[1] /= vertices.length;
  center[2] /= vertices.length;

  return center;
}

const patchCenter = calculatePatchCenter(basePatchVertices);

/* =========================================================
   5. SHADERS
   =========================================================
   В WebGL2 используются vertex shader + fragment shader.
   Tessellation shader в браузере нет, поэтому:
   - сетка создаётся в JS;
   - карта высот применяется в vertex shader.
*/

const terrainVertexShaderSource = `#version 300 es

/*
  TERRAIN VERTEX SHADER
  ------------------------------------------------------------
  В OpenGL 4.x похожая логика делилась бы между TES и vertex/fragment стадиями.
  В WebGL2 этот shader получает уже готовые вершины сетки и делает главное:
  1) берёт координаты вершины aPosition;
  2) берёт UV aTexCoord;
  3) читает height map;
  4) смещает вершину по Y;
  5) считает нормаль по соседним texel height map;
  6) умножает позицию на projection * view * model.
*/

in vec3 aPosition;
in vec2 aTexCoord;

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

uniform sampler2D uHeightMap;
uniform float uHeightScale;

// В настоящем TCS по заданию сюда передавалась бы позиция камеры.
// В WebGL2 она передаётся в shader как uniform и используется также во fragment shader.
uniform vec3 uCameraPosition;

out vec3 vWorldPosition;
out vec2 vTexCoord;
out float vHeight;
out vec3 vNormal;
out float vCameraDistance;

vec3 calculateNormalFromHeightMap(vec2 uv) {
  /*
    Нормаль считаем по соседним значениям карты высот.
    Это нужно для освещения рельефа.

    Важно:
    1.0 / ${HEIGHT_MAP_SIZE}.0 соответствует карте высот 256x256.
  */
  vec2 texel = vec2(1.0 / ${HEIGHT_MAP_SIZE}.0, 1.0 / ${HEIGHT_MAP_SIZE}.0); // texel — размер одного пикселя height map в UV

  float hL = texture(uHeightMap, uv - vec2(texel.x, 0.0)).r; // hL — высота слева от текущей точки
  float hR = texture(uHeightMap, uv + vec2(texel.x, 0.0)).r; // hR — высота справа от текущей точки
  float hD = texture(uHeightMap, uv - vec2(0.0, texel.y)).r; // hD — высота снизу от текущей точки
  float hU = texture(uHeightMap, uv + vec2(0.0, texel.y)).r; // hU — высота сверху от текущей точки

  float dx = (hL - hR) * uHeightScale; // dx — наклон поверхности по оси X
  float dz = (hD - hU) * uHeightScale; // dz — наклон поверхности по оси Z

  return normalize(vec3(dx, 0.22, dz)); // итоговая нормаль для освещения
}

void main() {
  vec3 position = aPosition;

  // Читаем высоту из height map. Диапазон: 0..1.
  float height = texture(uHeightMap, aTexCoord).r;

  /*
    Displacement mapping:
    вершина поднимается/опускается по Y.

    -0.34 центрирует рельеф, чтобы он не весь уходил вверх.
    uHeightScale приходит из HTML-слайдера "Высота".
  */
  position.y = (height - 0.34) * uHeightScale;

  vec4 worldPosition = uModelMatrix * vec4(position, 1.0);

  vWorldPosition = worldPosition.xyz;
  vTexCoord = aTexCoord;
  vHeight = height;
  vNormal = normalize(mat3(uModelMatrix) * calculateNormalFromHeightMap(aTexCoord));

  // Расстояние от текущей точки поверхности до камеры.
  // Для самого LOD в WebGL2 используется JS-функция calculateAdaptiveTessellationLevel(),
  // но этот uniform показывает, как camera position передаётся на GPU.
  vCameraDistance = distance(uCameraPosition, worldPosition.xyz);

  gl_Position = uProjectionMatrix * uViewMatrix * worldPosition;
}
`;

const terrainFragmentShaderSource = `#version 300 es

/*
  TERRAIN FRAGMENT SHADER
  ------------------------------------------------------------
  Этот shader отвечает не за геометрию, а за цвет пикселя:
  - получает высоту vHeight, нормаль vNormal и мировую позицию;
  - выбирает цвет по высоте: вода / земля / трава / камень / снег;
  - считает простое освещение Blinn-Phong: ambient + diffuse + specular.
*/

precision highp float;

in vec3 vWorldPosition;
in vec2 vTexCoord;
in float vHeight;
in vec3 vNormal;
in float vCameraDistance;

uniform vec3 uLightDirection;
uniform vec3 uCameraPosition;

out vec4 fragColor;

vec3 getTerrainColor(float h) {
  /*
    Цвет по высоте.
    Где менять внешний вид:
    - water, dirt, grass, rock, snow — базовые цвета;
    - smoothstep(...) — диапазоны переходов.
  */
  vec3 water = vec3(0.05, 0.18, 0.35);
  vec3 dirt  = vec3(0.35, 0.24, 0.13);
  vec3 grass = vec3(0.13, 0.46, 0.17);
  vec3 rock  = vec3(0.40, 0.40, 0.39);
  vec3 snow  = vec3(0.92, 0.94, 0.96);

  vec3 color = water;
  color = mix(color, dirt,  smoothstep(0.25, 0.36, h));
  color = mix(color, grass, smoothstep(0.34, 0.52, h));
  color = mix(color, rock,  smoothstep(0.58, 0.75, h));
  color = mix(color, snow,  smoothstep(0.78, 0.94, h));

  return color;
}

void main() {
  vec3 N = normalize(vNormal);
  vec3 L = normalize(-uLightDirection);
  vec3 V = normalize(uCameraPosition - vWorldPosition);
  vec3 H = normalize(L + V);

  float diffuse = max(dot(N, L), 0.0);
  float specular = pow(max(dot(N, H), 0.0), 32.0) * 0.25;

  vec3 baseColor = getTerrainColor(vHeight);

  // Небольшая вариация цвета, чтобы рельеф не был однотонным.
  float smallVariation = sin(vTexCoord.x * 90.0) * sin(vTexCoord.y * 90.0) * 0.025;
  baseColor += smallVariation;

  vec3 ambient = baseColor * 0.30;
  vec3 lit = baseColor * diffuse * 0.95;
  vec3 highlight = vec3(1.0, 0.95, 0.8) * specular;

  // Лёгкая воздушная перспектива: дальние точки чуть темнее.
  // Это не LOD, а визуальная подсказка глубины; можно удалить без влияния на тесселяцию.
  float distanceFog = smoothstep(18.0, 38.0, vCameraDistance);
  vec3 fogColor = vec3(0.055, 0.075, 0.105);
  vec3 finalColor = mix(ambient + lit + highlight, fogColor, distanceFog * 0.18);

  fragColor = vec4(finalColor, 1.0);
}
`;

const wireVertexShaderSource = `#version 300 es

in vec3 aPosition;
in vec2 aTexCoord;

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;
uniform sampler2D uHeightMap;
uniform float uHeightScale;

void main() {
  vec3 position = aPosition;
  float height = texture(uHeightMap, aTexCoord).r;

  // +0.012 поднимает сетку над поверхностью, чтобы не было z-fighting.
  position.y = (height - 0.34) * uHeightScale + 0.012;

  gl_Position = uProjectionMatrix * uViewMatrix * uModelMatrix * vec4(position, 1.0);
}
`;

const wireFragmentShaderSource = `#version 300 es
precision highp float;
out vec4 fragColor;
void main() {
  fragColor = vec4(0.01, 0.03, 0.04, 0.76);
}
`;

/* =========================================================
   6. SHADER UTILS
   ========================================================= */

function compileShader(type, source) {
  const shader = gl.createShader(type);
  gl.shaderSource(shader, source);
  gl.compileShader(shader);

  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    const info = gl.getShaderInfoLog(shader);
    console.error(source);
    gl.deleteShader(shader);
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
const wireProgram = createProgram(wireVertexShaderSource, wireFragmentShaderSource);

// terrainLocations — адреса переменных shader program, который рисует сам ландшафт.
// Мы получаем их один раз, чтобы в render loop быстро передавать данные в GPU.
const terrainLocations = {
  attributes: {
    position: gl.getAttribLocation(terrainProgram, 'aPosition'), // aPosition — координаты вершины сетки патча
    texCoord: gl.getAttribLocation(terrainProgram, 'aTexCoord'), // aTexCoord — UV-координаты для чтения height map
  },
  uniforms: {
    projectionMatrix: gl.getUniformLocation(terrainProgram, 'uProjectionMatrix'), // матрица проекции: 3D -> экран
    viewMatrix: gl.getUniformLocation(terrainProgram, 'uViewMatrix'),             // матрица камеры: положение и направление взгляда
    modelMatrix: gl.getUniformLocation(terrainProgram, 'uModelMatrix'),           // матрица модели: положение ландшафта в мире
    heightMap: gl.getUniformLocation(terrainProgram, 'uHeightMap'),               // текстура карты высот 256x256
    heightScale: gl.getUniformLocation(terrainProgram, 'uHeightScale'),           // множитель высоты: насколько сильно поднимать вершины по Y
    lightDirection: gl.getUniformLocation(terrainProgram, 'uLightDirection'),     // направление света для diffuse/specular освещения
    cameraPosition: gl.getUniformLocation(terrainProgram, 'uCameraPosition'),     // позиция камеры; в задании она нужна для LOD, здесь ещё для освещения/тумана
  },
};

// wireLocations — адреса переменных shader program, который рисует линии сетки.
// Wireframe нужен для визуальной проверки: при приближении сетка должна становиться плотнее.
const wireLocations = {
  attributes: {
    position: gl.getAttribLocation(wireProgram, 'aPosition'), // aPosition — координаты вершины линии сетки
    texCoord: gl.getAttribLocation(wireProgram, 'aTexCoord'), // aTexCoord — UV, чтобы линии поднялись по той же height map, что и поверхность
  },
  uniforms: {
    projectionMatrix: gl.getUniformLocation(wireProgram, 'uProjectionMatrix'), // матрица проекции для линий
    viewMatrix: gl.getUniformLocation(wireProgram, 'uViewMatrix'),             // матрица камеры для линий
    modelMatrix: gl.getUniformLocation(wireProgram, 'uModelMatrix'),           // матрица модели для линий
    heightMap: gl.getUniformLocation(wireProgram, 'uHeightMap'),               // та же карта высот, что у основного ландшафта
    heightScale: gl.getUniformLocation(wireProgram, 'uHeightScale'),           // тот же масштаб высоты, чтобы сетка не отставала от рельефа
  },
};

/* =========================================================
   7. PROCEDURAL HEIGHT MAP 256x256
   =========================================================
   Текстура создаётся в JS, поэтому нет внешних картинок и CORS-ошибок.
*/

// randomHash — псевдослучайное значение для целочисленной точки (x, y).
// Это не настоящий random(), а повторяемая формула: при тех же x/y всегда получится тот же шум.
function randomHash(x, y) {
  const value = Math.sin(x * 127.1 + y * 311.7) * 43758.5453123; // value — псевдослучайная дробь на основе координат
  return value - Math.floor(value); // оставляем только дробную часть: диапазон 0..1
}

// smoothstep01 — сглаживание коэффициента интерполяции.
// Без него шум между клетками выглядел бы более "ломаным".
function smoothstep01(t) {
  return t * t * (3.0 - 2.0 * t); // t — доля перехода между двумя соседними точками шума
}

// valueNoise — базовый двумерный шум.
// Берём 4 значения в углах клетки и плавно смешиваем их по X и Y.
function valueNoise(x, y) {
  const x0 = Math.floor(x); // x0 — левая граница текущей клетки шума
  const y0 = Math.floor(y); // y0 — нижняя граница текущей клетки шума
  const x1 = x0 + 1;        // x1 — правая граница клетки
  const y1 = y0 + 1;        // y1 — верхняя граница клетки

  const sx = smoothstep01(x - x0); // sx — плавный коэффициент смешивания по X
  const sy = smoothstep01(y - y0); // sy — плавный коэффициент смешивания по Y

  const n00 = randomHash(x0, y0); // n00 — шум в левом нижнем углу клетки
  const n10 = randomHash(x1, y0); // n10 — шум в правом нижнем углу клетки
  const n01 = randomHash(x0, y1); // n01 — шум в левом верхнем углу клетки
  const n11 = randomHash(x1, y1); // n11 — шум в правом верхнем углу клетки

  const ix0 = n00 * (1.0 - sx) + n10 * sx; // ix0 — нижняя интерполяция по X
  const ix1 = n01 * (1.0 - sx) + n11 * sx; // ix1 — верхняя интерполяция по X

  return ix0 * (1.0 - sy) + ix1 * sy; // финальная интерполяция по Y: высота в точке (x, y)
}

// fractalNoise — фрактальный шум для карты высот.
// Он складывает несколько valueNoise разной частоты: крупные холмы + мелкие детали.
function fractalNoise(x, y) {
  let amplitude = 1.0; // amplitude — сила текущей октавы шума
  let frequency = 1.0; // frequency — частота текущей октавы: чем выше, тем мельче детали
  let sum = 0.0;       // sum — накопленная сумма всех слоёв шума
  let maxSum = 0.0;    // maxSum — сумма амплитуд, нужна для нормализации в диапазон около 0..1

  // Октава — отдельный слой шума. Каждый следующий слой мельче и слабее предыдущего.
  for (let octave = 0; octave < 6; octave++) {
    sum += valueNoise(x * frequency, y * frequency) * amplitude; // добавляем текущий слой в общую высоту
    maxSum += amplitude;                                         // учитываем вес текущего слоя
    amplitude *= 0.5;                                            // следующая октава влияет слабее
    frequency *= 2.0;                                            // следующая октава даёт более мелкие детали
  }

  return sum / maxSum; // нормализованный шум, который потом записывается в height map
}

// createHeightMapTexture — создаёт procedural height map 256x256 и загружает её в GPU.
// В задании разрешено взять карту из файла или сгенерировать процедурно; здесь выбран procedural noise.
function createHeightMapTexture() {
  const size = HEIGHT_MAP_SIZE; // size — размер карты высот: 256x256

  const heightCanvas = document.createElement('canvas'); // heightCanvas — временный canvas для генерации пикселей height map
  heightCanvas.width = size;                             // ширина canvas = 256
  heightCanvas.height = size;                            // высота canvas = 256

  const ctx = heightCanvas.getContext('2d');             // ctx — 2D-контекст, через него записываем пиксели
  const imageData = ctx.createImageData(size, size);     // imageData — массив RGBA-данных будущей текстуры

  // Двойной цикл проходит по каждому пикселю карты высот.
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const u = x / size; // u — горизонтальная UV-координата пикселя в диапазоне 0..1
      const v = y / size; // v — вертикальная UV-координата пикселя в диапазоне 0..1

      // h — высота текущего пикселя. fractalNoise создаёт плавные природные неровности.
      let h = fractalNoise(u * 5.5, v * 5.5);

      // hill1/hill2/hill3 — крупные холмы поверх шума, чтобы рельеф имел читаемую форму.
      const hill1 = Math.exp(-((u - 0.28) ** 2 + (v - 0.34) ** 2) * 18.0); // hill1 — холм около точки (0.28, 0.34)
      const hill2 = Math.exp(-((u - 0.68) ** 2 + (v - 0.62) ** 2) * 26.0); // hill2 — холм около точки (0.68, 0.62)
      const hill3 = Math.exp(-((u - 0.52) ** 2 + (v - 0.22) ** 2) * 38.0); // hill3 — холм около точки (0.52, 0.22)

      // Смешиваем базовый шум и холмы. Коэффициенты — веса влияния каждого слоя.
      h = h * 0.62 + hill1 * 0.22 + hill2 * 0.20 + hill3 * 0.14;
      h = Math.pow(h, 1.25);             // повышаем контраст: вершины становятся выразительнее
      h = Math.max(0, Math.min(1, h));   // ограничиваем высоту диапазоном 0..1

      const value = Math.floor(h * 255); // value — высота, переведённая в цвет 0..255
      const index = (y * size + x) * 4;  // index — позиция пикселя в RGBA-массиве

      imageData.data[index + 0] = value; // R — высота
      imageData.data[index + 1] = value; // G — та же высота, потому что карта чёрно-белая
      imageData.data[index + 2] = value; // B — та же высота
      imageData.data[index + 3] = 255;   // A — непрозрачность пикселя
    }
  }

  ctx.putImageData(imageData, 0, 0); // переносим рассчитанные пиксели на canvas

  const texture = gl.createTexture();            // texture — объект WebGL-текстуры
  gl.bindTexture(gl.TEXTURE_2D, texture);        // делаем её активной 2D-текстурой
  gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false); // не переворачиваем изображение по Y

  // Загружаем canvas в видеопамять как RGBA-текстуру.
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, heightCanvas);

  // LINEAR сглаживает чтение между соседними пикселями карты высот.
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);       // фильтр при уменьшении текстуры
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);       // фильтр при увеличении текстуры
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);    // не повторять текстуру по U/S за краями
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);    // не повторять текстуру по V/T за краями

  gl.bindTexture(gl.TEXTURE_2D, null); // отвязываем текстуру, чтобы случайно не менять её дальше
  return texture;                      // возвращаем готовую height map для shader
}

const heightMapTexture = createHeightMapTexture();

/* =========================================================
   8. ADAPTIVE LOD
   ========================================================= */

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value));
}

function roundToEven(value) {
  // WebGL2 не умеет настоящий fractional_even_spacing.
  // Здесь используется близкая по смыслу учебная имитация:
  // уровень округляется к ближайшему чётному числу, поэтому сетка
  // перестраивается не хаотично, а более предсказуемыми шагами.
  return Math.max(2, Math.round(value / 2) * 2);
}

function calculateDistanceToPatch(cameraPosition) {
  // Расстояние считаем от позиции камеры до центра исходного патча.
  const dx = cameraPosition[0] - patchCenter[0]; // dx — разница по X между камерой и центром патча
  const dy = cameraPosition[1] - patchCenter[1]; // dy — разница по Y между камерой и центром патча
  const dz = cameraPosition[2] - patchCenter[2]; // dz — разница по Z между камерой и центром патча
  return Math.sqrt(dx * dx + dy * dy + dz * dz); // евклидово расстояние: sqrt(dx² + dy² + dz²)
}

function calculateAdaptiveTessellationLevel(cameraPosition) {
  // Это главный блок задания 2.1.
  // В OpenGL 4.x этот код был бы внутри TCS и записывал бы значения в
  // gl_TessLevelOuter[0..3] и gl_TessLevelInner[0..1].
  // В WebGL2 TCS нет, поэтому уровень считается здесь, а затем по нему
  // пересоздаётся сетка патча.
  const distance = calculateDistanceToPatch(cameraPosition); // distance — расстояние от камеры до центра патча
  const maxLevel = Number(ui.maxTessellationLevel.value);    // maxLevel — максимальный уровень детализации из UI-слайдера

  /*
    Формула из задания:
    level = max(1, maxLevel / distance)

    Чем ближе камера, тем меньше distance и тем больше rawLevel.
    Math.max(distance, 0.001) защищает от деления на ноль.
  */
  const rawLevel = Math.max(1.0, maxLevel / Math.max(distance, 0.001)); // rawLevel — непрерывный уровень LOD до ограничений

  // clampedLevel ограничивает LOD, чтобы браузер не получил слишком много треугольников.
  const clampedLevel = clamp(rawLevel, 8, 160);              // нижний/верхний предел плотности сетки
  const tessellationLevel = roundToEven(clampedLevel);      // tessellationLevel — итоговый чётный уровень сетки

  return { distance, rawLevel, tessellationLevel };         // данные нужны для UI и пересоздания mesh
}

/* =========================================================
   9. СОЗДАНИЕ СЕТКИ ПАТЧА
   ========================================================= */

let terrainMesh = null;
let lastTessellationLevel = -1;

function createTessellatedPatchGeometry(tessellationLevel) {
  // Это CPU-замена аппаратного Tessellation Primitive Generator.
  // На вход приходит один уровень LOD, а на выходе получается регулярная сетка.
  // В OpenGL 4.x эту сетку создал бы аппаратный тесселятор между TCS и TES.
  const positions = [];       // positions — координаты вершин сетки: x, y, z
  const texcoords = [];       // texcoords — UV-координаты вершин для чтения карты высот
  const triangleIndices = []; // triangleIndices — индексы для рисования поверхности треугольниками
  const lineIndices = [];     // lineIndices — индексы для рисования wireframe-сетки линиями

  // Вершины сетки. Например, level=80 даёт 81x81 вершину.
  for (let z = 0; z <= tessellationLevel; z++) {      // z — номер строки сетки
    for (let x = 0; x <= tessellationLevel; x++) {    // x — номер столбца сетки
      const u = x / tessellationLevel;                // u — горизонтальная координата внутри патча: 0..1
      const v = z / tessellationLevel;                // v — вертикальная координата внутри патча: 0..1

      // Интерполяция внутри исходного патча 10x10.
      const px = -PATCH_HALF_SIZE + u * PATCH_SIZE;   // px — X-координата вершины в мире
      const py = 0.0;                                  // py — начальная высота; настоящий рельеф задаст vertex shader
      const pz = -PATCH_HALF_SIZE + v * PATCH_SIZE;   // pz — Z-координата вершины в мире

      positions.push(px, py, pz); // добавляем координату вершины
      texcoords.push(u, v);       // добавляем UV для этой же вершины
    }
  }

  // Индексы треугольников и линий wireframe.
  for (let z = 0; z < tessellationLevel; z++) {       // z — строка текущей ячейки
    for (let x = 0; x < tessellationLevel; x++) {     // x — столбец текущей ячейки
      const row = tessellationLevel + 1;              // row — количество вершин в одной строке сетки
      const i0 = z * row + x;                         // i0 — левый нижний угол ячейки
      const i1 = z * row + x + 1;                     // i1 — правый нижний угол ячейки
      const i2 = (z + 1) * row + x;                   // i2 — левый верхний угол ячейки
      const i3 = (z + 1) * row + x + 1;               // i3 — правый верхний угол ячейки

      // Один квадрат сетки разбивается на два треугольника.
      triangleIndices.push(i0, i2, i1);               // первый треугольник квадрата
      triangleIndices.push(i1, i2, i3);               // второй треугольник квадрата

      // Линии для отображения wireframe-сетки.
      lineIndices.push(i0, i1);                       // нижнее ребро ячейки
      lineIndices.push(i0, i2);                       // левое ребро ячейки

      if (x === tessellationLevel - 1) lineIndices.push(i1, i3); // правый край всей сетки
      if (z === tessellationLevel - 1) lineIndices.push(i2, i3); // верхний край всей сетки
    }
  }

  return { positions, texcoords, triangleIndices, lineIndices }; // готовая геометрия патча
}

function deleteTerrainMesh(mesh) {
  // Удаляем старые GPU-буферы перед созданием новой сетки.
  if (!mesh) return;

  gl.deleteVertexArray(mesh.terrainVao);
  gl.deleteVertexArray(mesh.wireVao);
  gl.deleteBuffer(mesh.positionBuffer);
  gl.deleteBuffer(mesh.texcoordBuffer);
  gl.deleteBuffer(mesh.triangleIndexBuffer);
  gl.deleteBuffer(mesh.lineIndexBuffer);
}

function createTerrainMesh(tessellationLevel) {
  const geometry = createTessellatedPatchGeometry(tessellationLevel); // geometry — CPU-массивы вершин, UV и индексов для текущего LOD

  const positionBuffer = gl.createBuffer();      // positionBuffer — GPU-буфер координат вершин
  const texcoordBuffer = gl.createBuffer();      // texcoordBuffer — GPU-буфер UV-координат
  const triangleIndexBuffer = gl.createBuffer(); // triangleIndexBuffer — GPU-буфер индексов треугольников
  const lineIndexBuffer = gl.createBuffer();     // lineIndexBuffer — GPU-буфер индексов wireframe-линий

  const IndexArrayType = geometry.positions.length / 3 > 65535 ? Uint32Array : Uint16Array; // тип индексов зависит от числа вершин
  const indexType = IndexArrayType === Uint32Array ? gl.UNSIGNED_INT : gl.UNSIGNED_SHORT;   // WebGL-константа для drawElements

  // VAO для залитой поверхности.
  // VAO запоминает, какие буферы подключены к каким атрибутам shader program.
  const terrainVao = gl.createVertexArray();
  gl.bindVertexArray(terrainVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(geometry.positions), gl.STATIC_DRAW);
  gl.vertexAttribPointer(terrainLocations.attributes.position, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(terrainLocations.attributes.position);

  gl.bindBuffer(gl.ARRAY_BUFFER, texcoordBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(geometry.texcoords), gl.STATIC_DRAW);
  gl.vertexAttribPointer(terrainLocations.attributes.texCoord, 2, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(terrainLocations.attributes.texCoord);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, triangleIndexBuffer);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new IndexArrayType(geometry.triangleIndices), gl.STATIC_DRAW);

  // VAO для wireframe.
  const wireVao = gl.createVertexArray();
  gl.bindVertexArray(wireVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.vertexAttribPointer(wireLocations.attributes.position, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(wireLocations.attributes.position);

  gl.bindBuffer(gl.ARRAY_BUFFER, texcoordBuffer);
  gl.vertexAttribPointer(wireLocations.attributes.texCoord, 2, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(wireLocations.attributes.texCoord);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, lineIndexBuffer);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new IndexArrayType(geometry.lineIndices), gl.STATIC_DRAW);

  gl.bindVertexArray(null);

  return {
    terrainVao,
    wireVao,
    positionBuffer,
    texcoordBuffer,
    triangleIndexBuffer,
    lineIndexBuffer,
    triangleIndexCount: geometry.triangleIndices.length,
    lineIndexCount: geometry.lineIndices.length,
    indexType,
    tessellationLevel,
    vertexCount: geometry.positions.length / 3,
    triangleCount: geometry.triangleIndices.length / 3,
  };
}

function updateTerrainMeshIfNeeded(tessellationLevel) {
  // Пересоздаём сетку только когда LOD реально изменился.
  // Это важная оптимизация: не нужно каждый кадр создавать новые буферы.
  if (tessellationLevel === lastTessellationLevel) return; // если уровень тот же — оставляем старую сетку

  deleteTerrainMesh(terrainMesh);                         // удаляем старые VAO/VBO/IBO из GPU-памяти
  terrainMesh = createTerrainMesh(tessellationLevel);     // создаём новую сетку под новый LOD
  lastTessellationLevel = tessellationLevel;              // запоминаем последний применённый уровень
}

/* =========================================================
   10. КАМЕРА
   ========================================================= */

const camera = {
  // Где менять стартовый вид камеры:
  yaw: -0.65,      // yaw — горизонтальный поворот камеры вокруг ландшафта
  pitch: -0.55,    // pitch — вертикальный наклон камеры
  distance: 13.5,  // distance — расстояние камеры до центра патча; именно оно влияет на LOD
};

let isDragging = false; // isDragging — зажата ли мышь для вращения камеры
let lastMouseX = 0;     // lastMouseX — предыдущая X-позиция мыши для расчёта dx
let lastMouseY = 0;     // lastMouseY — предыдущая Y-позиция мыши для расчёта dy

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

  // Ограничиваем pitch, чтобы камера не переворачивалась.
  camera.pitch = Math.max(-1.35, Math.min(-0.08, camera.pitch));
});

canvas.addEventListener('wheel', (event) => {
  event.preventDefault();

  camera.distance += event.deltaY * 0.018;
  camera.distance = Math.max(6.5, Math.min(26.0, camera.distance));
}, { passive: false });

function createViewMatrix(timeSeconds) {
  const yaw = ui.autoRotateToggle.checked ? camera.yaw + timeSeconds * 0.22 : camera.yaw; // yaw — текущий горизонтальный угол камеры
  const pitch = camera.pitch;                                                            // pitch — текущий вертикальный угол камеры
  const distance = camera.distance;                                                       // distance — радиус орбиты камеры вокруг центра

  const eyeX = Math.sin(yaw) * Math.cos(pitch) * distance; // eyeX — X-позиция камеры
  const eyeY = Math.sin(-pitch) * distance;                // eyeY — Y-позиция камеры
  const eyeZ = Math.cos(yaw) * Math.cos(pitch) * distance; // eyeZ — Z-позиция камеры

  const viewMatrix = mat4.create();                                           // viewMatrix — матрица вида камеры
  mat4.lookAt(viewMatrix, [eyeX, eyeY, eyeZ], [0, 0, 0], [0, 1, 0]);          // камера смотрит в центр патча

  return {
    viewMatrix,                         // матрица для shader
    cameraPosition: [eyeX, eyeY, eyeZ], // позиция камеры для LOD и освещения
  };
}

/* =========================================================
   11. DRAW
   ========================================================= */

function resizeCanvasToDisplaySize() {
  // Подгоняем реальное разрешение canvas под CSS-размер.
  const dpr = window.devicePixelRatio || 1;
  const width = Math.max(1, Math.floor(canvas.clientWidth * dpr));
  const height = Math.max(1, Math.floor(canvas.clientHeight * dpr));

  if (canvas.width !== width || canvas.height !== height) {
    canvas.width = width;
    canvas.height = height;
  }
}

function setCommonTerrainUniforms(programLocations, projectionMatrix, viewMatrix) {
  const modelMatrix = mat4.create();
  mat4.identity(modelMatrix);

  gl.uniformMatrix4fv(programLocations.uniforms.projectionMatrix, false, projectionMatrix);
  gl.uniformMatrix4fv(programLocations.uniforms.viewMatrix, false, viewMatrix);
  gl.uniformMatrix4fv(programLocations.uniforms.modelMatrix, false, modelMatrix);
  gl.uniform1f(programLocations.uniforms.heightScale, Number(ui.heightScale.value));

  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, heightMapTexture);
  gl.uniform1i(programLocations.uniforms.heightMap, 0);
}

function drawTerrain(projectionMatrix, viewMatrix, cameraPosition) {
  gl.useProgram(terrainProgram);
  setCommonTerrainUniforms(terrainLocations, projectionMatrix, viewMatrix);

  // Направление света. Где менять освещение: поменяй этот вектор.
  gl.uniform3fv(terrainLocations.uniforms.lightDirection, [-0.35, -0.9, -0.45]);
  gl.uniform3fv(terrainLocations.uniforms.cameraPosition, cameraPosition);

  gl.bindVertexArray(terrainMesh.terrainVao);
  gl.drawElements(gl.TRIANGLES, terrainMesh.triangleIndexCount, terrainMesh.indexType, 0);
  gl.bindVertexArray(null);
}

function drawWireframe(projectionMatrix, viewMatrix) {
  if (!ui.wireframeToggle.checked) return;

  gl.useProgram(wireProgram);
  setCommonTerrainUniforms(wireLocations, projectionMatrix, viewMatrix);

  gl.bindVertexArray(terrainMesh.wireVao);

  gl.enable(gl.BLEND);
  gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
  gl.drawElements(gl.LINES, terrainMesh.lineIndexCount, terrainMesh.indexType, 0);
  gl.disable(gl.BLEND);

  gl.bindVertexArray(null);
}

function updateInfoPanel(distance, lod) {
  ui.distanceInfo.textContent = distance.toFixed(2);
  ui.lodInfo.textContent = String(lod);

  if (terrainMesh) {
    ui.verticesInfo.textContent = String(terrainMesh.vertexCount);
    ui.trianglesInfo.textContent = String(terrainMesh.triangleCount);
  }
}

/* =========================================================
   12. RENDER LOOP
   ========================================================= */

function render(now) {
  const timeSeconds = now * 0.001; // timeSeconds — время в секундах, нужно для авто-вращения камеры

  resizeCanvasToDisplaySize(); // синхронизируем размер canvas с размером окна

  const { viewMatrix, cameraPosition } = createViewMatrix(timeSeconds);       // получаем матрицу камеры и её позицию
  const lodData = calculateAdaptiveTessellationLevel(cameraPosition);         // считаем distance и adaptive tessellation level

  updateTerrainMeshIfNeeded(lodData.tessellationLevel);                      // перестраиваем сетку, если LOD изменился
  updateInfoPanel(lodData.distance, lodData.tessellationLevel);              // выводим distance/LOD/число вершин в UI

  gl.viewport(0, 0, canvas.width, canvas.height);
  gl.clearColor(0.055, 0.075, 0.105, 1.0);
  gl.clearDepth(1.0);

  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);
  gl.disable(gl.CULL_FACE);

  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  const projectionMatrix = mat4.create();
  mat4.perspective(projectionMatrix, Math.PI / 4, canvas.width / canvas.height, 0.1, 100.0);

  drawTerrain(projectionMatrix, viewMatrix, cameraPosition);
  drawWireframe(projectionMatrix, viewMatrix);

  requestAnimationFrame(render);
}

requestAnimationFrame(render);
