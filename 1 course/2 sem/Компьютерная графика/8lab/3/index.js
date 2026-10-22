'use strict';

/* =========================================================
   0. МИНИ-БИБЛИОТЕКА МАТЕМАТИКИ
   ========================================================= */

const vec3 = {
  fromValues(x, y, z) {
    return new Float32Array([x, y, z]);
  },

  create() {
    return new Float32Array([0, 0, 0]);
  },

  cross(out, a, b) {
    const ax = a[0], ay = a[1], az = a[2];
    const bx = b[0], by = b[1], bz = b[2];

    out[0] = ay * bz - az * by;
    out[1] = az * bx - ax * bz;
    out[2] = ax * by - ay * bx;

    return out;
  },

  normalize(out, a) {
    const x = a[0], y = a[1], z = a[2];
    const length = Math.hypot(x, y, z);

    if (length > 0.000001) {
      out[0] = x / length;
      out[1] = y / length;
      out[2] = z / length;
    } else {
      out[0] = 0;
      out[1] = 0;
      out[2] = 0;
    }

    return out;
  },
};

const mat4 = {
  create() {
    return new Float32Array([
      1, 0, 0, 0,
      0, 1, 0, 0,
      0, 0, 1, 0,
      0, 0, 0, 1,
    ]);
  },

  perspective(out, fovy, aspect, near, far) {
    const f = 1.0 / Math.tan(fovy / 2);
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

  lookAt(out, eye, center, up) {
    let x0, x1, x2;
    let y0, y1, y2;
    let z0, z1, z2;

    z0 = eye[0] - center[0];
    z1 = eye[1] - center[1];
    z2 = eye[2] - center[2];

    let len = Math.hypot(z0, z1, z2);
    if (len === 0) {
      z2 = 1;
    } else {
      z0 /= len;
      z1 /= len;
      z2 /= len;
    }

    x0 = up[1] * z2 - up[2] * z1;
    x1 = up[2] * z0 - up[0] * z2;
    x2 = up[0] * z1 - up[1] * z0;

    len = Math.hypot(x0, x1, x2);
    if (len === 0) {
      x0 = 0;
      x1 = 0;
      x2 = 0;
    } else {
      x0 /= len;
      x1 /= len;
      x2 /= len;
    }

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


/* =========================================================
   ВАЖНО ПРО WEBGL2:
   В обычном OpenGL 4.x это делается Geometry Shader-ом:
     triangles -> line_strip, max_vertices = 2
   Но WebGL2 физически НЕ поддерживает Geometry Shader, TCS/TES и GL_PATCHES.

   Поэтому в этой браузерной версии сделан корректный эквивалент:
   - основной рельеф рисуется как треугольная сетка;
   - для каждого треугольника в JavaScript вычисляется центр и нормаль;
   - создаётся отдельная line geometry: 2 вершины на одну нормаль;
   - клавиша N включает/выключает отрисовку этих линий.

   То есть логика полностью повторяет идею geometry shader из лекции,
   но реализована средствами WebGL2, потому что настоящего GS в WebGL2 нет.

   Где смотреть задание 3 в коде:
   - SHADERS: NORMAL DEBUG LINES
   - createNormalLineGeometry()
   - calculateTriangleNormal()
   - NORMAL DEBUG TOGGLE
   - drawNormalDebug()
   ========================================================= */

/* =========================================================
   1. CANVAS И WEBGL2
   ========================================================= */

const canvas = document.getElementById('glcanvas');
const gl = canvas.getContext('webgl2');

if (!gl) {
  throw new Error('WebGL2 не поддерживается этим браузером.');
}


/* =========================================================
   2. UI
   ========================================================= */

const ui = {
  maxTessellationLevel: document.getElementById('maxTessellationLevel'), // слайдер максимального уровня детализации
  heightScale: document.getElementById('heightScale'),                   // слайдер силы высоты рельефа
  wireframeToggle: document.getElementById('wireframeToggle'),           // checkbox показа сетки
  autoRotateToggle: document.getElementById('autoRotateToggle'),         // checkbox авто-вращения камеры

  maxTessellationLevelValue: document.getElementById(
    'maxTessellationLevelValue'
  ), // текстовое значение текущего max LOD
  heightScaleValue: document.getElementById('heightScaleValue'),          // текстовое значение текущей высоты

  distanceInfo: document.getElementById('distanceInfo'), // вывод расстояния от камеры до патча
  lodInfo: document.getElementById('lodInfo'),           // вывод текущего LOD
  meshInfo: document.getElementById('meshInfo'),         // вывод количества вершин/треугольников
  normalInfo: document.getElementById('normalInfo'),     // статус режима нормалей: ON/OFF
};

function bindSlider(input, output, decimals = 0) {
  const update = () => {
    output.textContent = Number(input.value).toFixed(decimals);
  };

  input.addEventListener('input', update);
  update();
}

bindSlider(ui.maxTessellationLevel, ui.maxTessellationLevelValue, 0);
bindSlider(ui.heightScale, ui.heightScaleValue, 2);

/* =========================================================
   3. ИСХОДНЫЙ ПАТЧ 10×10 ИЗ 4 ВЕРШИН
   ========================================================= */

const PATCH_SIZE = 10.0;                  // PATCH_SIZE — размер исходного квадратного патча: 10x10
const PATCH_HALF_SIZE = PATCH_SIZE / 2.0; // PATCH_HALF_SIZE — половина размера, чтобы координаты шли от -5 до +5

// basePatchVertices — 4 контрольные вершины исходного патча.
// В OpenGL 4.x именно такой patch из 4 вершин подавался бы в tessellation pipeline.
const basePatchVertices = [
  [-PATCH_HALF_SIZE, 0.0, -PATCH_HALF_SIZE], // левый нижний угол патча
  [PATCH_HALF_SIZE, 0.0, -PATCH_HALF_SIZE],  // правый нижний угол патча
  [PATCH_HALF_SIZE, 0.0, PATCH_HALF_SIZE],   // правый верхний угол патча
  [-PATCH_HALF_SIZE, 0.0, PATCH_HALF_SIZE],  // левый верхний угол патча
];

function calculatePatchCenter(vertices) {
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
   4. SHADERS: TERRAIN
   ========================================================= */

const terrainVertexShaderSource = `#version 300 es

/*
  VERTEX SHADER ОСНОВНОГО ЛАНДШАФТА

  Его задача:
  1) получить вершину сетки патча: aPosition;
  2) получить UV-координату: aTexCoord;
  3) взять высоту из height map;
  4) сместить вершину по Y;
  5) посчитать нормаль по соседним значениям height map;
  6) передать данные во fragment shader для освещения.

  В OpenGL 4.x после тесселяции эту работу часто делает TES.
  В WebGL2 TES нет, поэтому displacement выполняется здесь.
*/

in vec3 aPosition;
in vec2 aTexCoord;

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

/*
  uHeightMap — процедурная текстура 256x256.
  В ней яркость пикселя хранит высоту:
  - 0.0 = низко;
  - 1.0 = высоко.
*/
uniform sampler2D uHeightMap;

/*
  uHeightScale — множитель высоты из UI.
  Чем больше значение, тем сильнее рельеф вытягивается по Y.
*/
uniform float uHeightScale;

out vec3 vWorldPosition;
out vec2 vTexCoord;
out float vHeight;
out vec3 vNormal;

vec3 calculateNormalFromHeightMap(vec2 uv) {
  /*
    Нормаль нужна для освещения.

    Берём 4 соседние высоты вокруг текущего UV:
    hL — слева, hR — справа, hD — снизу, hU — сверху.

    По разности высот получаем наклон поверхности.
    Если справа выше, нормаль наклонится в одну сторону;
    если слева выше — в другую.
  */
  vec2 texel = vec2(1.0 / 256.0, 1.0 / 256.0); // texel — размер одного пикселя карты высот в UV

  float hL = texture(uHeightMap, uv - vec2(texel.x, 0.0)).r; // hL — height Left: высота слева
  float hR = texture(uHeightMap, uv + vec2(texel.x, 0.0)).r; // hR — height Right: высота справа
  float hD = texture(uHeightMap, uv - vec2(0.0, texel.y)).r; // hD — height Down: высота снизу
  float hU = texture(uHeightMap, uv + vec2(0.0, texel.y)).r; // hU — height Up: высота сверху

  float dx = (hL - hR) * uHeightScale; // dx — наклон поверхности по X
  float dz = (hD - hU) * uHeightScale; // dz — наклон поверхности по Z

  /*
    0.22 — вертикальная составляющая нормали.
    Она делает нормаль не горизонтальной, а направленной вверх.
  */
  return normalize(vec3(dx, 0.22, dz));
}

void main() {
  vec3 position = aPosition;

  /*
    Читаем высоту из height map.
    texture(...).r берёт красный канал, но карта чёрно-белая,
    поэтому R=G=B и любого канала было бы достаточно.
  */
  float height = texture(uHeightMap, aTexCoord).r;

  /*
    DISPLACEMENT / КАРТА ВЫСОТ:
    здесь плоская сетка превращается в рельеф.

    (height - 0.34) делает часть поверхности ниже нуля,
    чтобы ландшафт был не просто поднят вверх, а имел впадины.
  */
  position.y = (height - 0.34) * uHeightScale;

  vec4 worldPosition = uModelMatrix * vec4(position, 1.0);

  vWorldPosition = worldPosition.xyz;
  vTexCoord = aTexCoord;
  vHeight = height;

  /*
    Нормаль переводим из локального пространства в мировое.
    Так освещение остаётся правильным, даже если модель повернуть/масштабировать.
  */
  mat3 normalMatrix = mat3(uModelMatrix);
  vNormal = normalize(normalMatrix * calculateNormalFromHeightMap(aTexCoord));

  /*
    Итоговая позиция вершины на экране:
    model -> view -> projection.
  */
  gl_Position = uProjectionMatrix * uViewMatrix * worldPosition;
}
`;

const terrainFragmentShaderSource = `#version 300 es

precision highp float;

/*
  FRAGMENT SHADER ОСНОВНОГО ЛАНДШАФТА

  Его задача:
  1) получить высоту и нормаль из vertex shader;
  2) выбрать цвет поверхности по высоте;
  3) посчитать освещение по модели Блинна-Фонга:
     ambient + diffuse + specular.
*/

in vec3 vWorldPosition;
in vec2 vTexCoord;
in float vHeight;
in vec3 vNormal;

uniform vec3 uLightDirection;
uniform vec3 uCameraPosition;

out vec4 fragColor;

vec3 getTerrainColor(float h) {
  /*
    Простая раскраска по высоте:
    низко — вода/тёмные зоны,
    средне — земля/трава,
    высоко — камни/снег.
  */
  vec3 water = vec3(0.05, 0.18, 0.35);
  vec3 dirt = vec3(0.36, 0.25, 0.14);
  vec3 grass = vec3(0.15, 0.48, 0.18);
  vec3 rock = vec3(0.42, 0.42, 0.40);
  vec3 snow = vec3(0.92, 0.94, 0.96);

  vec3 color = water;

  color = mix(color, dirt, smoothstep(0.26, 0.36, h));
  color = mix(color, grass, smoothstep(0.34, 0.52, h));
  color = mix(color, rock, smoothstep(0.58, 0.75, h));
  color = mix(color, snow, smoothstep(0.78, 0.94, h));

  return color;
}

void main() {
  vec3 N = normalize(vNormal);
  vec3 L = normalize(-uLightDirection);
  vec3 V = normalize(uCameraPosition - vWorldPosition);
  vec3 H = normalize(L + V);

  /*
    diffuse — насколько поверхность смотрит на источник света.
    dot(N, L) = 1, если нормаль направлена прямо на свет.
  */
  float diffuse = max(dot(N, L), 0.0);

  /*
    specular — небольшой блик по модели Блинна-Фонга.
    H — halfway vector между направлением света и направлением на камеру.
  */
  float specular = pow(max(dot(N, H), 0.0), 32.0) * 0.25;

  vec3 baseColor = getTerrainColor(vHeight);

  /*
    Небольшая процедурная вариация цвета, чтобы поверхность
    не выглядела абсолютно однотонной.
  */
  float smallVariation =
    sin(vTexCoord.x * 90.0) *
    sin(vTexCoord.y * 90.0) *
    0.025;

  baseColor += smallVariation;

  vec3 ambient = baseColor * 0.28;
  vec3 lit = baseColor * diffuse * 0.95;
  vec3 highlight = vec3(1.0, 0.95, 0.8) * specular;

  fragColor = vec4(ambient + lit + highlight, 1.0);
}
`;

/* =========================================================
   5. SHADERS: WIREFRAME
   ========================================================= */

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

  position.y = (height - 0.34) * uHeightScale + 0.012;

  gl_Position =
    uProjectionMatrix *
    uViewMatrix *
    uModelMatrix *
    vec4(position, 1.0);
}
`;

const wireFragmentShaderSource = `#version 300 es

precision highp float;

out vec4 fragColor;

void main() {
  fragColor = vec4(0.02, 0.04, 0.05, 0.78);
}
`;

/* =========================================================
   6. SHADERS: NORMAL DEBUG LINES

   WebGL2 не имеет Geometry Shader.
   Поэтому линии нормалей создаются как обычная line geometry.

   Каждая нормаль:
   - начинается в центре треугольника;
   - заканчивается по направлению нормали;
   - рисуется поверх рельефа.
   ========================================================= */

const normalVertexShaderSource = `#version 300 es

/*
  VERTEX SHADER ДЛЯ DEBUG-НОРМАЛЕЙ

  В WebGL2 Geometry Shader нет, поэтому сами линии уже заранее
  построены в JavaScript в createNormalLineGeometry().

  Здесь shader только переводит вершины этих линий
  из model space в clip space.
*/

in vec3 aPosition;

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

void main() {
  gl_Position =
    uProjectionMatrix *
    uViewMatrix *
    uModelMatrix *
    vec4(aPosition, 1.0);
}
`;

const normalFragmentShaderSource = `#version 300 es

precision highp float;

/*
  FRAGMENT SHADER ДЛЯ DEBUG-НОРМАЛЕЙ

  Все линии нормалей рисуются одним цветом.
  Жёлтый выбран специально: он хорошо виден и на траве, и на камнях.
*/

out vec4 fragColor;

void main() {
  fragColor = vec4(1.0, 0.9, 0.05, 1.0);
}
`;

/* =========================================================
   7. SHADER UTILS
   ========================================================= */

function compileShader(type, source) {
  const shader = gl.createShader(type);

  gl.shaderSource(shader, source);
  gl.compileShader(shader);

  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    const info = gl.getShaderInfoLog(shader);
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
    throw new Error(`Ошибка линковки программы:\n${info}`);
  }

  return program;
}

const terrainProgram = createProgram(
  terrainVertexShaderSource,
  terrainFragmentShaderSource
);

const wireProgram = createProgram(
  wireVertexShaderSource,
  wireFragmentShaderSource
);

const normalProgram = createProgram(
  normalVertexShaderSource,
  normalFragmentShaderSource
);

// terrainLocations — адреса переменных shader program для основной поверхности ландшафта.
const terrainLocations = {
  attributes: {
    position: gl.getAttribLocation(terrainProgram, 'aPosition'), // координаты вершин рельефа
    texCoord: gl.getAttribLocation(terrainProgram, 'aTexCoord'), // UV для чтения height map
  },

  uniforms: {
    projectionMatrix: gl.getUniformLocation(
      terrainProgram,
      'uProjectionMatrix'
    ), // матрица проекции: переводит 3D в экранные координаты
    viewMatrix: gl.getUniformLocation(terrainProgram, 'uViewMatrix'),   // матрица камеры
    modelMatrix: gl.getUniformLocation(terrainProgram, 'uModelMatrix'), // матрица модели

    heightMap: gl.getUniformLocation(terrainProgram, 'uHeightMap'),     // текстура карты высот
    heightScale: gl.getUniformLocation(terrainProgram, 'uHeightScale'), // масштаб высоты рельефа

    lightDirection: gl.getUniformLocation(terrainProgram, 'uLightDirection'), // направление света
    cameraPosition: gl.getUniformLocation(terrainProgram, 'uCameraPosition'), // позиция камеры для бликов
  },
};

// wireLocations — адреса переменных shader program для wireframe-сетки.
const wireLocations = {
  attributes: {
    position: gl.getAttribLocation(wireProgram, 'aPosition'), // координаты вершин линий сетки
    texCoord: gl.getAttribLocation(wireProgram, 'aTexCoord'), // UV, чтобы сетка поднималась по height map
  },

  uniforms: {
    projectionMatrix: gl.getUniformLocation(wireProgram, 'uProjectionMatrix'), // матрица проекции для линий
    viewMatrix: gl.getUniformLocation(wireProgram, 'uViewMatrix'),             // матрица камеры для линий
    modelMatrix: gl.getUniformLocation(wireProgram, 'uModelMatrix'),           // матрица модели для линий

    heightMap: gl.getUniformLocation(wireProgram, 'uHeightMap'),               // карта высот для сетки
    heightScale: gl.getUniformLocation(wireProgram, 'uHeightScale'),           // масштаб высоты для сетки
  },
};

// normalLocations — адреса переменных shader program для debug-линий нормалей.
// Здесь нет heightMap, потому что линии нормалей уже заранее посчитаны в JS.
const normalLocations = {
  attributes: {
    position: gl.getAttribLocation(normalProgram, 'aPosition'), // координаты начала/конца линии нормали
  },

  uniforms: {
    projectionMatrix: gl.getUniformLocation(normalProgram, 'uProjectionMatrix'), // матрица проекции для нормалей
    viewMatrix: gl.getUniformLocation(normalProgram, 'uViewMatrix'),             // матрица камеры для нормалей
    modelMatrix: gl.getUniformLocation(normalProgram, 'uModelMatrix'),           // матрица модели для нормалей
  },
};

/* =========================================================
   8. PROCEDURAL HEIGHT MAP 256×256

   Важно:
   heightValues сохраняются в JS, чтобы можно было построить
   линии нормалей по тем же высотам, что и текстура.
   ========================================================= */

const HEIGHT_MAP_SIZE = 256; // HEIGHT_MAP_SIZE — размер карты высот: 256x256
const heightValues = new Float32Array(HEIGHT_MAP_SIZE * HEIGHT_MAP_SIZE); // heightValues — копия высот на CPU для расчёта debug-нормалей

// randomHash — псевдослучайное значение для точки шума.
// Нужно, чтобы procedural height map каждый запуск строилась одинаково, без внешней картинки.
function randomHash(x, y) {
  const value = Math.sin(x * 127.1 + y * 311.7) * 43758.5453123; // value — дробное число, полученное из координат
  return value - Math.floor(value); // возвращаем дробную часть 0..1
}

// smoothstep01 — сглаживает переход между соседними случайными значениями.
function smoothstep01(t) {
  return t * t * (3.0 - 2.0 * t); // t — коэффициент перехода от 0 до 1
}

// valueNoise — базовый плавный шум по четырём углам клетки.
function valueNoise(x, y) {
  const x0 = Math.floor(x); // x0 — левая граница клетки шума
  const y0 = Math.floor(y); // y0 — нижняя граница клетки шума

  const x1 = x0 + 1; // x1 — правая граница клетки
  const y1 = y0 + 1; // y1 — верхняя граница клетки

  const sx = smoothstep01(x - x0); // sx — сглаженная доля по X внутри клетки
  const sy = smoothstep01(y - y0); // sy — сглаженная доля по Y внутри клетки

  const n00 = randomHash(x0, y0); // n00 — значение шума в левом нижнем углу
  const n10 = randomHash(x1, y0); // n10 — значение шума в правом нижнем углу
  const n01 = randomHash(x0, y1); // n01 — значение шума в левом верхнем углу
  const n11 = randomHash(x1, y1); // n11 — значение шума в правом верхнем углу

  const ix0 = n00 * (1.0 - sx) + n10 * sx; // ix0 — интерполяция нижних углов по X
  const ix1 = n01 * (1.0 - sx) + n11 * sx; // ix1 — интерполяция верхних углов по X

  return ix0 * (1.0 - sy) + ix1 * sy; // смешивание по Y: итоговая высота в точке
}

// fractalNoise — несколько слоёв valueNoise разной частоты.
// Так рельеф получает и крупные формы, и мелкие неровности.
function fractalNoise(x, y) {
  let amplitude = 1.0; // amplitude — сила текущего слоя шума
  let frequency = 1.0; // frequency — частота текущего слоя
  let sum = 0.0;       // sum — сумма всех слоёв
  let maxSum = 0.0;    // maxSum — сумма амплитуд для нормализации

  for (let octave = 0; octave < 6; octave++) { // octave — номер слоя шума
    sum += valueNoise(x * frequency, y * frequency) * amplitude; // добавляем слой к высоте
    maxSum += amplitude;                                         // накапливаем вес слоя

    amplitude *= 0.5; // следующий слой слабее
    frequency *= 2.0; // следующий слой мельче
  }

  return sum / maxSum; // нормализованная высота 0..1
}

function createHeightMapTexture() {
  const size = HEIGHT_MAP_SIZE; // size — размер height map: 256x256

  const heightCanvas = document.createElement('canvas'); // heightCanvas — временный canvas для генерации карты высот
  heightCanvas.width = size;                             // ширина карты
  heightCanvas.height = size;                            // высота карты

  const ctx = heightCanvas.getContext('2d');         // ctx — 2D-контекст для записи пикселей
  const imageData = ctx.createImageData(size, size); // imageData — RGBA-массив пикселей карты высот

  for (let y = 0; y < size; y++) {       // y — строка пикселя height map
    for (let x = 0; x < size; x++) {     // x — столбец пикселя height map
      const u = x / size;                // u — горизонтальная UV-координата 0..1
      const v = y / size;                // v — вертикальная UV-координата 0..1

      let h = fractalNoise(u * 5.5, v * 5.5); // h — базовая высота из фрактального шума

      const hill1 = Math.exp(
        -((u - 0.28) * (u - 0.28) + (v - 0.34) * (v - 0.34)) * 18.0
      ); // hill1 — первый крупный холм

      const hill2 = Math.exp(
        -((u - 0.68) * (u - 0.68) + (v - 0.62) * (v - 0.62)) * 26.0
      ); // hill2 — второй крупный холм

      const hill3 = Math.exp(
        -((u - 0.52) * (u - 0.52) + (v - 0.22) * (v - 0.22)) * 38.0
      ); // hill3 — третий крупный холм

      h = h * 0.62 + hill1 * 0.22 + hill2 * 0.2 + hill3 * 0.14; // смешивание шума и холмов
      h = Math.pow(h, 1.25);                                  // усиление контраста высот
      h = Math.max(0, Math.min(1, h));                        // ограничение высоты диапазоном 0..1

      heightValues[y * size + x] = h; // heightValues — копия высот на CPU для построения линий нормалей

      const value = Math.floor(h * 255); // value — высота как яркость пикселя 0..255
      const index = (y * size + x) * 4;  // index — позиция пикселя в RGBA-массиве

      imageData.data[index + 0] = value; // R — высота
      imageData.data[index + 1] = value; // G — высота
      imageData.data[index + 2] = value; // B — высота
      imageData.data[index + 3] = 255;   // A — непрозрачность
    }
  }

  ctx.putImageData(imageData, 0, 0); // записываем массив пикселей на canvas

  const texture = gl.createTexture(); // texture — WebGL-текстура карты высот

  gl.bindTexture(gl.TEXTURE_2D, texture); // выбираем texture как активную 2D-текстуру

  gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false); // не переворачиваем height map при загрузке

  gl.texImage2D(
    gl.TEXTURE_2D,
    0,
    gl.RGBA,
    gl.RGBA,
    gl.UNSIGNED_BYTE,
    heightCanvas
  ); // загружаем canvas в GPU как текстуру

  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);    // сглаживание при уменьшении
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);    // сглаживание при увеличении

  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE); // не повторять текстуру по U
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE); // не повторять текстуру по V

  gl.bindTexture(gl.TEXTURE_2D, null); // отвязываем текстуру

  return texture; // возвращаем готовую height map
}

const heightMapTexture = createHeightMapTexture();

/* =========================================================
   9. HEIGHT SAMPLING FOR NORMAL LINES

   Для debug-нормалей нужно посчитать реальную высоту вершины
   на CPU так же, как это делает vertex shader.
   ========================================================= */

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value));
}

function sampleHeightNearest(u, v) {
  // Переводим UV-координату вершины в координату пикселя height map.
  const x = clamp(
    Math.round(u * (HEIGHT_MAP_SIZE - 1)), // x — ближайший пиксель по горизонтали
    0,
    HEIGHT_MAP_SIZE - 1
  );
  const y = clamp(
    Math.round(v * (HEIGHT_MAP_SIZE - 1)), // y — ближайший пиксель по вертикали
    0,
    HEIGHT_MAP_SIZE - 1
  );

  return heightValues[y * HEIGHT_MAP_SIZE + x]; // возвращаем высоту из CPU-массива
}

function getDisplacedY(u, v, heightScale) {
  const h = sampleHeightNearest(u, v);     // h — высота из карты высот в точке UV
  return (h - 0.34) * heightScale;         // та же формула смещения, что и в vertex shader
}

/* =========================================================
   10. ADAPTIVE LOD
   ========================================================= */

function roundToEven(value) {
  return Math.max(2, Math.round(value / 2) * 2); // округление LOD к чётному числу: имитация плавного even-spacing
}

function calculateDistanceToPatch(cameraPosition) {
  const dx = cameraPosition[0] - patchCenter[0]; // dx — расстояние по X от камеры до центра патча
  const dy = cameraPosition[1] - patchCenter[1]; // dy — расстояние по Y
  const dz = cameraPosition[2] - patchCenter[2]; // dz — расстояние по Z

  return Math.sqrt(dx * dx + dy * dy + dz * dz); // итоговое 3D-расстояние
}

function calculateAdaptiveTessellationLevel(cameraPosition) {
  const distance = calculateDistanceToPatch(cameraPosition); // distance — чем меньше, тем выше LOD
  const maxLevel = Number(ui.maxTessellationLevel.value);    // maxLevel — максимальная детализация из UI

  const rawLevel = Math.max(1.0, maxLevel / Math.max(distance, 0.001)); // формула задания: max(1, maxLevel / distance)

  const clampedLevel = clamp(rawLevel, 8, 160); // ограничение, чтобы сетка не стала слишком тяжёлой

  const evenLevel = roundToEven(clampedLevel);  // evenLevel — итоговый уровень с чётным округлением

  return {
    distance,                    // нужно для вывода в UI
    rawLevel,                    // исходное значение LOD до округления
    tessellationLevel: evenLevel, // итоговый уровень, по которому строится сетка
  };
}

/* =========================================================
   11. TERRAIN MESH + NORMAL DEBUG MESH
   ========================================================= */

/*
  Настройки debug-нормалей.

  NORMAL_LINE_LENGTH — длина каждой линии нормали.
  Увеличить, если преподавателю плохо видно направление.

  NORMAL_SURFACE_OFFSET — небольшой подъём старта линии над поверхностью.
  Он нужен, чтобы линия не "дрожала" и не сливалась с треугольником
  из-за z-fighting.
*/
const NORMAL_LINE_LENGTH = 0.35;
const NORMAL_SURFACE_OFFSET = 0.03;

let terrainMesh = null;          // terrainMesh — текущие GPU-буферы ландшафта, сетки и нормалей
let lastTessellationLevel = -1; // lastTessellationLevel — последний применённый LOD
let lastNormalHeightScale = -1; // lastNormalHeightScale — последняя высота, при которой строились нормали

function createTessellatedPatchGeometry(tessellationLevel) {
  const positions = [];       // positions — координаты вершин сетки
  const texcoords = [];       // texcoords — UV-координаты для height map
  const triangleIndices = []; // triangleIndices — индексы треугольников поверхности
  const lineIndices = [];     // lineIndices — индексы линий wireframe

  for (let z = 0; z <= tessellationLevel; z++) {
    for (let x = 0; x <= tessellationLevel; x++) {
      const u = x / tessellationLevel;
      const v = z / tessellationLevel;

      const px = -PATCH_HALF_SIZE + u * PATCH_SIZE;
      const py = 0.0;
      const pz = -PATCH_HALF_SIZE + v * PATCH_SIZE;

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

      triangleIndices.push(i0, i2, i1);
      triangleIndices.push(i1, i2, i3);

      lineIndices.push(i0, i1);
      lineIndices.push(i0, i2);

      if (x === tessellationLevel - 1) {
        lineIndices.push(i1, i3);
      }

      if (z === tessellationLevel - 1) {
        lineIndices.push(i2, i3);
      }
    }
  }

  return {
    positions,
    texcoords,
    triangleIndices,
    lineIndices,
  };
}

function calculateTriangleNormal(a, b, c) {
  // Нормаль треугольника находится через векторное произведение двух его сторон.
  const ab = vec3.fromValues(b[0] - a[0], b[1] - a[1], b[2] - a[2]); // ab — первая сторона треугольника
  const ac = vec3.fromValues(c[0] - a[0], c[1] - a[1], c[2] - a[2]); // ac — вторая сторона треугольника

  const normal = vec3.create(); // normal — будущий перпендикуляр к плоскости треугольника

  vec3.cross(normal, ab, ac);      // cross(ab, ac) даёт направление нормали
  vec3.normalize(normal, normal);  // normalize делает длину нормали равной 1

  /*
    Если нормаль смотрит вниз, разворачиваем вверх.
    Для ландшафта это удобнее и нагляднее.
  */
  if (normal[1] < 0.0) {
    normal[0] *= -1.0;
    normal[1] *= -1.0;
    normal[2] *= -1.0;
  }

  if (!Number.isFinite(normal[0])) {
    return [0, 1, 0];
  }

  return [normal[0], normal[1], normal[2]];
}

function createNormalLineGeometry(geometry, heightScale) {
  const normalLinePositions = []; // normalLinePositions — координаты всех линий нормалей: start/end/start/end...

  /*
    Идём по индексам треугольников по 3 штуки:
    [ia, ib, ic] — это один треугольник сетки.

    Для каждого треугольника строим ровно одну нормаль:
    center -> center + normal * NORMAL_LINE_LENGTH.

    Это повторяет идею geometry shader из лекции:
    один входной triangle превращается в одну выходную line.
  */
  for (let i = 0; i < geometry.triangleIndices.length; i += 3) {
    const ia = geometry.triangleIndices[i + 0]; // ia — индекс первой вершины треугольника
    const ib = geometry.triangleIndices[i + 1]; // ib — индекс второй вершины треугольника
    const ic = geometry.triangleIndices[i + 2]; // ic — индекс третьей вершины треугольника

    const a = getDisplacedVertex(geometry, ia, heightScale); // a — первая вершина уже с высотой
    const b = getDisplacedVertex(geometry, ib, heightScale); // b — вторая вершина уже с высотой
    const c = getDisplacedVertex(geometry, ic, heightScale); // c — третья вершина уже с высотой

    const center = [
      (a[0] + b[0] + c[0]) / 3.0, // X центра треугольника
      (a[1] + b[1] + c[1]) / 3.0, // Y центра треугольника
      (a[2] + b[2] + c[2]) / 3.0, // Z центра треугольника
    ]; // center — точка, откуда начинается debug-нормаль

    const normal = calculateTriangleNormal(a, b, c); // normal — направление нормали треугольника

    const start = [center[0], center[1] + NORMAL_SURFACE_OFFSET, center[2]]; // start — начало линии чуть выше поверхности

    const end = [
      center[0] + normal[0] * NORMAL_LINE_LENGTH,                          // X конца линии
      center[1] + normal[1] * NORMAL_LINE_LENGTH + NORMAL_SURFACE_OFFSET,  // Y конца линии
      center[2] + normal[2] * NORMAL_LINE_LENGTH,                          // Z конца линии
    ]; // end — конец линии по направлению нормали

    normalLinePositions.push(
      start[0],
      start[1],
      start[2],
      end[0],
      end[1],
      end[2]
    );
  }

  return normalLinePositions;
}

function getDisplacedVertex(geometry, vertexIndex, heightScale) {
  const px = geometry.positions[vertexIndex * 3 + 0]; // px — X вершины из плоской сетки
  const pz = geometry.positions[vertexIndex * 3 + 2]; // pz — Z вершины из плоской сетки

  const u = geometry.texcoords[vertexIndex * 2 + 0];  // u — UV по горизонтали
  const v = geometry.texcoords[vertexIndex * 2 + 1];  // v — UV по вертикали

  const py = getDisplacedY(u, v, heightScale);        // py — высота вершины по карте высот

  return [px, py, pz]; // возвращаем вершину уже на реальном рельефе
}

function deleteTerrainMesh(mesh) {
  if (!mesh) {
    return;
  }

  gl.deleteVertexArray(mesh.terrainVao);
  gl.deleteVertexArray(mesh.wireVao);
  gl.deleteVertexArray(mesh.normalVao);

  gl.deleteBuffer(mesh.positionBuffer);
  gl.deleteBuffer(mesh.texcoordBuffer);
  gl.deleteBuffer(mesh.triangleIndexBuffer);
  gl.deleteBuffer(mesh.lineIndexBuffer);
  gl.deleteBuffer(mesh.normalLineBuffer);
}

function createTerrainMesh(tessellationLevel, heightScale) {
  const geometry = createTessellatedPatchGeometry(tessellationLevel); // geometry — все CPU-массивы для текущего LOD

  const positionBuffer = gl.createBuffer(); // positionBuffer — координаты вершин в GPU
  const texcoordBuffer = gl.createBuffer(); // texcoordBuffer — UV-координаты в GPU

  const triangleIndexBuffer = gl.createBuffer(); // triangleIndexBuffer — индексы треугольников
  const lineIndexBuffer = gl.createBuffer();     // lineIndexBuffer — индексы линий wireframe

  const IndexArrayType =
    geometry.positions.length / 3 > 65535 ? Uint32Array : Uint16Array; // выбираем тип индексов по числу вершин

  const indexType =
    IndexArrayType === Uint32Array ? gl.UNSIGNED_INT : gl.UNSIGNED_SHORT; // тип индексов для gl.drawElements

  /* ---------- TERRAIN VAO ---------- */

  const terrainVao = gl.createVertexArray();

  gl.bindVertexArray(terrainVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    new Float32Array(geometry.positions),
    gl.STATIC_DRAW
  );

  gl.vertexAttribPointer(
    terrainLocations.attributes.position,
    3,
    gl.FLOAT,
    false,
    0,
    0
  );

  gl.enableVertexAttribArray(terrainLocations.attributes.position);

  gl.bindBuffer(gl.ARRAY_BUFFER, texcoordBuffer);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    new Float32Array(geometry.texcoords),
    gl.STATIC_DRAW
  );

  gl.vertexAttribPointer(
    terrainLocations.attributes.texCoord,
    2,
    gl.FLOAT,
    false,
    0,
    0
  );

  gl.enableVertexAttribArray(terrainLocations.attributes.texCoord);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, triangleIndexBuffer);
  gl.bufferData(
    gl.ELEMENT_ARRAY_BUFFER,
    new IndexArrayType(geometry.triangleIndices),
    gl.STATIC_DRAW
  );

  /* ---------- WIREFRAME VAO ---------- */

  const wireVao = gl.createVertexArray();

  gl.bindVertexArray(wireVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);

  gl.vertexAttribPointer(
    wireLocations.attributes.position,
    3,
    gl.FLOAT,
    false,
    0,
    0
  );

  gl.enableVertexAttribArray(wireLocations.attributes.position);

  gl.bindBuffer(gl.ARRAY_BUFFER, texcoordBuffer);

  gl.vertexAttribPointer(
    wireLocations.attributes.texCoord,
    2,
    gl.FLOAT,
    false,
    0,
    0
  );

  gl.enableVertexAttribArray(wireLocations.attributes.texCoord);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, lineIndexBuffer);
  gl.bufferData(
    gl.ELEMENT_ARRAY_BUFFER,
    new IndexArrayType(geometry.lineIndices),
    gl.STATIC_DRAW
  );

  /* ---------- NORMAL DEBUG VAO ---------- */

  const normalLinePositions = createNormalLineGeometry(geometry, heightScale); // пары точек start/end для всех нормалей

  const normalVao = gl.createVertexArray();       // normalVao — VAO для debug-нормалей
  const normalLineBuffer = gl.createBuffer();     // normalLineBuffer — GPU-буфер линий нормалей

  gl.bindVertexArray(normalVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, normalLineBuffer);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    new Float32Array(normalLinePositions),
    gl.STATIC_DRAW
  );

  gl.vertexAttribPointer(
    normalLocations.attributes.position,
    3,
    gl.FLOAT,
    false,
    0,
    0
  );

  gl.enableVertexAttribArray(normalLocations.attributes.position);

  gl.bindVertexArray(null);

  return {
    terrainVao,
    wireVao,
    normalVao,

    positionBuffer,
    texcoordBuffer,
    triangleIndexBuffer,
    lineIndexBuffer,
    normalLineBuffer,

    triangleIndexCount: geometry.triangleIndices.length,
    lineIndexCount: geometry.lineIndices.length,
    normalLineVertexCount: normalLinePositions.length / 3,

    indexType,
    tessellationLevel,

    vertexCount: geometry.positions.length / 3,
    triangleCount: geometry.triangleIndices.length / 3,
  };
}

function updateTerrainMeshIfNeeded(tessellationLevel) {
  const heightScale = Number(ui.heightScale.value); // heightScale — текущая сила высоты из UI

  const needRebuild =
    tessellationLevel !== lastTessellationLevel ||               // true, если изменился LOD
    Math.abs(heightScale - lastNormalHeightScale) > 0.0001;       // true, если изменилась высота, значит нормали надо пересчитать

  if (!needRebuild) {
    return; // если ни LOD, ни высота не изменились, старые буферы подходят
  }

  deleteTerrainMesh(terrainMesh); // удаляем старые GPU-буферы

  terrainMesh = createTerrainMesh(tessellationLevel, heightScale); // создаём новые буферы поверхности/сетки/нормалей

  lastTessellationLevel = tessellationLevel; // запоминаем текущий LOD
  lastNormalHeightScale = heightScale;       // запоминаем высоту, при которой построены нормали

  console.log(
    `LOD changed: ${tessellationLevel}`,
    `vertices: ${terrainMesh.vertexCount}`,
    `triangles: ${terrainMesh.triangleCount}`,
    `normal lines: ${terrainMesh.normalLineVertexCount / 2}`
  );
}

/* =========================================================
   12. КАМЕРА
   ========================================================= */

const camera = {
  yaw: -0.65,     // yaw — поворот камеры вокруг ландшафта по горизонтали
  pitch: -0.55,   // pitch — наклон камеры вверх/вниз
  distance: 13.5, // distance — расстояние камеры до центра; влияет на adaptive LOD
};

let isDragging = false; // isDragging — пользователь сейчас вращает камеру мышью или нет
let lastMouseX = 0;     // lastMouseX — предыдущая X-позиция мыши
let lastMouseY = 0;     // lastMouseY — предыдущая Y-позиция мыши

canvas.addEventListener('mousedown', (event) => {
  isDragging = true;
  lastMouseX = event.clientX;
  lastMouseY = event.clientY;
});

window.addEventListener('mouseup', () => {
  isDragging = false;
});

window.addEventListener('mousemove', (event) => {
  if (!isDragging) {
    return;
  }

  const dx = event.clientX - lastMouseX;
  const dy = event.clientY - lastMouseY;

  lastMouseX = event.clientX;
  lastMouseY = event.clientY;

  camera.yaw += dx * 0.008;
  camera.pitch += dy * 0.008;

  camera.pitch = Math.max(-1.35, Math.min(-0.08, camera.pitch));
});

canvas.addEventListener(
  'wheel',
  (event) => {
    event.preventDefault();

    camera.distance += event.deltaY * 0.018;
    camera.distance = Math.max(6.5, Math.min(26.0, camera.distance));
  },
  { passive: false }
);

function createViewMatrix(timeSeconds) {
  const yaw = ui.autoRotateToggle.checked
    ? camera.yaw + timeSeconds * 0.22
    : camera.yaw; // yaw — текущий горизонтальный угол камеры

  const pitch = camera.pitch;       // pitch — текущий вертикальный угол
  const distance = camera.distance; // distance — радиус орбиты камеры вокруг центра

  const eyeX = Math.sin(yaw) * Math.cos(pitch) * distance; // eyeX — координата камеры по X
  const eyeY = Math.sin(-pitch) * distance;                // eyeY — координата камеры по Y
  const eyeZ = Math.cos(yaw) * Math.cos(pitch) * distance; // eyeZ — координата камеры по Z

  const eye = vec3.fromValues(eyeX, eyeY, eyeZ); // eye — позиция камеры
  const center = vec3.fromValues(0, 0, 0);       // center — точка, в которую смотрит камера
  const up = vec3.fromValues(0, 1, 0);           // up — направление "вверх" для камеры

  const viewMatrix = mat4.create();              // viewMatrix — матрица вида
  mat4.lookAt(viewMatrix, eye, center, up);      // строим камеру, смотрящую на центр патча

  return {
    viewMatrix,                         // передаётся в shader
    cameraPosition: [eyeX, eyeY, eyeZ], // используется для LOD и освещения
  };
}

/* =========================================================
   13. NORMAL DEBUG TOGGLE

   Клавиша N включает / выключает режим отображения нормалей.
   ========================================================= */

let showNormals = false; // showNormals — флаг debug-режима: рисовать линии нормалей или нет

window.addEventListener('keydown', (event) => {
  /*
    event.repeat защищает от многократного переключения,
    если пользователь зажал N и браузер начал повторять keydown.
    Так режим меняется ровно по нажатию, без мигания.
  */
  if (event.repeat) {
    return;
  }

  if (
    event.key === 'n' ||
    event.key === 'N' ||
    event.key === 'т' ||
    event.key === 'Т'
  ) {
    showNormals = !showNormals;
    updateNormalInfo();
  }
});

function updateNormalInfo() {
  ui.normalInfo.textContent = showNormals
    ? 'Normals: ON (N)'
    : 'Normals: OFF (N)';
  ui.normalInfo.style.color = showNormals ? '#facc15' : '#d1d5db';
}

updateNormalInfo();

/* =========================================================
   14. DRAW
   ========================================================= */

function resizeCanvasToDisplaySize() {
  /*
    Canvas в HTML растягивается CSS-ом на всю доступную область.
    Но WebGL рисует не в CSS-пиксели, а во внутренний буфер canvas.width/height.

    Здесь мы каждый кадр проверяем реальный размер canvas на экране
    и синхронизируем с ним внутренний WebGL-буфер.

    Где менять:
    - Размер сцены меняется в style.css: .app, .stage, .panel.
    - Здесь обычно ничего менять не нужно.
  */
  const dpr = window.devicePixelRatio || 1;
  const displayWidth = Math.max(1, Math.floor(canvas.clientWidth * dpr));
  const displayHeight = Math.max(1, Math.floor(canvas.clientHeight * dpr));

  if (canvas.width !== displayWidth || canvas.height !== displayHeight) {
    canvas.width = displayWidth;
    canvas.height = displayHeight;
  }
}

function drawTerrain(projectionMatrix, viewMatrix, cameraPosition) {
  const modelMatrix = mat4.create();

  gl.useProgram(terrainProgram);

  gl.uniformMatrix4fv(
    terrainLocations.uniforms.projectionMatrix,
    false,
    projectionMatrix
  );

  gl.uniformMatrix4fv(terrainLocations.uniforms.viewMatrix, false, viewMatrix);
  gl.uniformMatrix4fv(
    terrainLocations.uniforms.modelMatrix,
    false,
    modelMatrix
  );

  gl.uniform1f(
    terrainLocations.uniforms.heightScale,
    Number(ui.heightScale.value)
  );

  gl.uniform3fv(
    terrainLocations.uniforms.lightDirection,
    vec3.fromValues(-0.35, -0.9, -0.45)
  );

  gl.uniform3fv(terrainLocations.uniforms.cameraPosition, cameraPosition);

  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, heightMapTexture);
  gl.uniform1i(terrainLocations.uniforms.heightMap, 0);

  gl.bindVertexArray(terrainMesh.terrainVao);

  gl.drawElements(
    gl.TRIANGLES,
    terrainMesh.triangleIndexCount,
    terrainMesh.indexType,
    0
  );

  gl.bindVertexArray(null);
}

function drawWireframe(projectionMatrix, viewMatrix) {
  if (!ui.wireframeToggle.checked) {
    return;
  }

  const modelMatrix = mat4.create();

  gl.useProgram(wireProgram);

  gl.uniformMatrix4fv(
    wireLocations.uniforms.projectionMatrix,
    false,
    projectionMatrix
  );

  gl.uniformMatrix4fv(wireLocations.uniforms.viewMatrix, false, viewMatrix);
  gl.uniformMatrix4fv(wireLocations.uniforms.modelMatrix, false, modelMatrix);

  gl.uniform1f(
    wireLocations.uniforms.heightScale,
    Number(ui.heightScale.value)
  );

  gl.activeTexture(gl.TEXTURE0);
  gl.bindTexture(gl.TEXTURE_2D, heightMapTexture);
  gl.uniform1i(wireLocations.uniforms.heightMap, 0);

  gl.bindVertexArray(terrainMesh.wireVao);

  gl.enable(gl.BLEND);
  gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);

  gl.drawElements(
    gl.LINES,
    terrainMesh.lineIndexCount,
    terrainMesh.indexType,
    0
  );

  gl.disable(gl.BLEND);

  gl.bindVertexArray(null);
}

function drawNormalDebug(projectionMatrix, viewMatrix) {
  if (!showNormals || !terrainMesh) {
    return;
  }

  const modelMatrix = mat4.create();

  gl.useProgram(normalProgram);

  gl.uniformMatrix4fv(
    normalLocations.uniforms.projectionMatrix,
    false,
    projectionMatrix
  );

  gl.uniformMatrix4fv(normalLocations.uniforms.viewMatrix, false, viewMatrix);
  gl.uniformMatrix4fv(normalLocations.uniforms.modelMatrix, false, modelMatrix);

  gl.bindVertexArray(terrainMesh.normalVao);

  /*
    Рисуем линии нормалей поверх поверхности.

    DEPTH_TEST оставляем включённым:
    - видимые нормали показываются корректно;
    - линии с обратной стороны ландшафта не просвечивают сквозь горы;
    - NORMAL_SURFACE_OFFSET защищает от z-fighting рядом с поверхностью.
  */
  gl.lineWidth(1.0);

  gl.drawArrays(gl.LINES, 0, terrainMesh.normalLineVertexCount);

  gl.bindVertexArray(null);
}

function updateInfoPanel(distance, lod) {
  ui.distanceInfo.textContent = `Distance: ${distance.toFixed(2)}`;
  ui.lodInfo.textContent = `LOD: ${lod}`;

  if (terrainMesh) {
    ui.meshInfo.textContent = `Vertices: ${terrainMesh.vertexCount} | Triangles: ${terrainMesh.triangleCount}`;
  }
}

/* =========================================================
   15. RENDER LOOP
   ========================================================= */

function render(now) {
  const timeSeconds = now * 0.001; // timeSeconds — время в секундах для авто-вращения

  resizeCanvasToDisplaySize(); // обновляем размер WebGL-буфера

  const { viewMatrix, cameraPosition } = createViewMatrix(timeSeconds); // viewMatrix — камера, cameraPosition — её координаты

  const lodData = calculateAdaptiveTessellationLevel(cameraPosition); // lodData — distance/rawLevel/tessellationLevel

  updateTerrainMeshIfNeeded(lodData.tessellationLevel); // пересоздаём mesh и normal lines, если LOD/высота изменились
  updateInfoPanel(lodData.distance, lodData.tessellationLevel); // обновляем текстовую информацию

  gl.viewport(0, 0, canvas.width, canvas.height);

  gl.clearColor(0.055, 0.075, 0.105, 1.0);
  gl.clearDepth(1.0);

  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);

  gl.disable(gl.CULL_FACE);

  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  const projectionMatrix = mat4.create();

  mat4.perspective(
    projectionMatrix,
    (45.0 * Math.PI) / 180.0,
    canvas.width / canvas.height,
    0.1,
    100.0
  );

  drawTerrain(projectionMatrix, viewMatrix, cameraPosition);
  drawWireframe(projectionMatrix, viewMatrix);
  drawNormalDebug(projectionMatrix, viewMatrix);

  requestAnimationFrame(render);
}

/* =========================================================
   16. START
   ========================================================= */

requestAnimationFrame(render);
