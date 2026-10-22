'use strict';

/* =========================================================
   1. CANVAS, WEBGL2 И UI
   ========================================================= */

const canvas = document.getElementById('glcanvas');
const gl = canvas.getContext('webgl2', { antialias: true });

if (!gl) {
  alert('WebGL2 не поддерживается этим браузером. Открой в Chrome/Edge/Firefox.');
  throw new Error('WebGL2 is not supported');
}

// Все HTML-элементы собираются в ui, чтобы дальше обращаться к ним коротко: ui.bloomToggle, ui.fpsInfo и т.д.
const ui = {
  bloomToggle: document.getElementById('bloomToggle'),
  vignetteToggle: document.getElementById('vignetteToggle'),
  grainToggle: document.getElementById('grainToggle'),
  dofToggle: document.getElementById('dofToggle'),
  colorGradingToggle: document.getElementById('colorGradingToggle'),
  animationToggle: document.getElementById('animationToggle'),
  adaptiveQualityToggle: document.getElementById('adaptiveQualityToggle'),
  modelMotionToggle: document.getElementById('modelMotionToggle'),
  fpsLoad: document.getElementById('fpsLoad'),
  focusObject: document.getElementById('focusObject'),
  bloomStrength: document.getElementById('bloomStrength'),
  vignetteStrength: document.getElementById('vignetteStrength'),
  grainStrength: document.getElementById('grainStrength'),
  dofStrength: document.getElementById('dofStrength'),
  colorGradingStrength: document.getElementById('colorGradingStrength'),
  fpsLoadValue: document.getElementById('fpsLoadValue'),
  bloomStrengthValue: document.getElementById('bloomStrengthValue'),
  vignetteStrengthValue: document.getElementById('vignetteStrengthValue'),
  grainStrengthValue: document.getElementById('grainStrengthValue'),
  dofStrengthValue: document.getElementById('dofStrengthValue'),
  colorGradingStrengthValue: document.getElementById('colorGradingStrengthValue'),
  fpsInfo: document.getElementById('fpsInfo'),
  qualityInfo: document.getElementById('qualityInfo'),
  fboInfo: document.getElementById('fboInfo'),
  focusInfo: document.getElementById('focusInfo'),
  loadInfo: document.getElementById('loadInfo'),
};

function bindSlider(input, output) {
  const update = () => { output.textContent = Number(input.value).toFixed(2); };
  input.addEventListener('input', update);
  update();
}

// Подключаем все ползунки: значение слайдера сразу выводится в текст рядом.
bindSlider(ui.bloomStrength, ui.bloomStrengthValue);
bindSlider(ui.vignetteStrength, ui.vignetteStrengthValue);
bindSlider(ui.grainStrength, ui.grainStrengthValue);
bindSlider(ui.dofStrength, ui.dofStrengthValue);
bindSlider(ui.colorGradingStrength, ui.colorGradingStrengthValue);
bindSlider(ui.fpsLoad, ui.fpsLoadValue);


/* =========================================================
   2. МИНИ-МАТЕМАТИКА ДЛЯ 3D
   =========================================================
   Здесь нет внешних библиотек. Поэтому проект запускается через Live Server
   без npm install и без import из node_modules.
*/

// Единичная матрица 4x4: базовое состояние без переноса, поворота и масштаба.
function mat4Identity() {
  return new Float32Array([1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1]);
}

// Матрица перспективы: задаёт угол обзора камеры, aspect и ближнюю/дальнюю плоскости отсечения.
function mat4Perspective(out, fovy, aspect, near, far) {
  const f = 1 / Math.tan(fovy / 2); // коэффициент перспективы: зависит от угла обзора
  const nf = 1 / (near - far);      // общий множитель для near/far
  out[0] = f / aspect; out[1] = 0; out[2] = 0; out[3] = 0;
  out[4] = 0; out[5] = f; out[6] = 0; out[7] = 0;
  out[8] = 0; out[9] = 0; out[10] = (far + near) * nf; out[11] = -1;
  out[12] = 0; out[13] = 0; out[14] = 2 * far * near * nf; out[15] = 0;
  return out;
}

// Нормализация делает длину вектора равной 1. Это нужно для направлений света, камеры и нормалей.
function vec3Normalize(v) {
  const l = Math.hypot(v[0], v[1], v[2]) || 1;
  return [v[0] / l, v[1] / l, v[2] / l];
}

// Вычитание векторов: часто используется, чтобы получить направление от одной точки к другой.
function vec3Subtract(a, b) {
  return [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
}

// Векторное произведение: строит вектор, перпендикулярный двум другим.
// В mat4LookAt оно помогает построить оси камеры.
function vec3Cross(a, b) {
  return [
    a[1] * b[2] - a[2] * b[1],
    a[2] * b[0] - a[0] * b[2],
    a[0] * b[1] - a[1] * b[0],
  ];
}

// Скалярное произведение: показывает, насколько два направления совпадают.
// В освещении через dot(N,L) считается сила diffuse-света.
function vec3Dot(a, b) {
  return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

// View matrix камеры.
// eye — позиция камеры, center — куда смотрим, up — направление вверх.
function mat4LookAt(out, eye, center, up) {
  const z = vec3Normalize(vec3Subtract(eye, center)); // назад от цели к камере
  const x = vec3Normalize(vec3Cross(up, z));          // вправо
  const y = vec3Cross(z, x);                          // вверх

  out[0] = x[0]; out[1] = y[0]; out[2] = z[0]; out[3] = 0;
  out[4] = x[1]; out[5] = y[1]; out[6] = z[1]; out[7] = 0;
  out[8] = x[2]; out[9] = y[2]; out[10] = z[2]; out[11] = 0;
  out[12] = -vec3Dot(x, eye); out[13] = -vec3Dot(y, eye); out[14] = -vec3Dot(z, eye); out[15] = 1;
  return out;
}

// Умножение матриц 4x4 в порядке a * b.
// Используется для сборки model matrix: перенос * поворот * масштаб.
function mat4Multiply(out, a, b) {
  const r = new Float32Array(16);
  for (let c = 0; c < 4; c++) {       // c — столбец результата
    for (let row = 0; row < 4; row++) { // row — строка результата
      r[c * 4 + row] =
        a[0 * 4 + row] * b[c * 4 + 0] +
        a[1 * 4 + row] * b[c * 4 + 1] +
        a[2 * 4 + row] * b[c * 4 + 2] +
        a[3 * 4 + row] * b[c * 4 + 3];
    }
  }
  out.set(r);
  return out;
}


// Умножает точку на матрицу и возвращает x/y/z/w.
// w нужен для перехода из clip-space в NDC при расчёте глубины DOF.
function mat4TransformPoint(m, p) {
  const x = p[0], y = p[1], z = p[2], w = 1.0;
  return [
    m[0] * x + m[4] * y + m[8]  * z + m[12] * w,
    m[1] * x + m[5] * y + m[9]  * z + m[13] * w,
    m[2] * x + m[6] * y + m[10] * z + m[14] * w,
    m[3] * x + m[7] * y + m[11] * z + m[15] * w,
  ];
}

// Добавляет перенос в матрицу: меняет положение объекта в сцене.
function mat4Translate(out, a, v) {
  const t = mat4Identity();
  t[12] = v[0]; t[13] = v[1]; t[14] = v[2];
  return mat4Multiply(out, a, t);
}

// Добавляет масштабирование в матрицу: приводит OBJ-модели к нужному размеру.
function mat4Scale(out, a, v) {
  const s = mat4Identity();
  s[0] = v[0]; s[5] = v[1]; s[10] = v[2];
  return mat4Multiply(out, a, s);
}

// Добавляет поворот вокруг оси Y: используется для медленного вращения моделей.
function mat4RotateY(out, a, rad) {
  const c = Math.cos(rad);
  const s = Math.sin(rad);
  const r = mat4Identity();
  r[0] = c; r[2] = -s; r[8] = s; r[10] = c;
  return mat4Multiply(out, a, r);
}

// Матрица нормалей: поворачивает нормали так же, как повернут объект.
function mat3NormalFromMat4(m) {
  // Для этой сцены масштаб равномерный, поэтому достаточно верхней 3x3 части.
  // Если сделать неравномерный scale, лучше считать inverse-transpose полностью.
  return new Float32Array([m[0], m[1], m[2], m[4], m[5], m[6], m[8], m[9], m[10]]);
}

function clamp(v, min, max) { return Math.max(min, Math.min(max, v)); }


/* =========================================================
   3. SHADER UTILS
   ========================================================= */

function compileShader(type, source) {
  const shader = gl.createShader(type);
  gl.shaderSource(shader, source);
  gl.compileShader(shader);
  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    const info = gl.getShaderInfoLog(shader);
    console.error(source);
    throw new Error('Ошибка компиляции шейдера: ' + info);
  }
  return shader;
}

function createProgram(vertexSource, fragmentSource) {
  const program = gl.createProgram();
  gl.attachShader(program, compileShader(gl.VERTEX_SHADER, vertexSource));
  gl.attachShader(program, compileShader(gl.FRAGMENT_SHADER, fragmentSource));
  gl.linkProgram(program);
  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
    throw new Error('Ошибка линковки программы: ' + gl.getProgramInfoLog(program));
  }
  return program;
}



/* =========================================================
   4. ШЕЙДЕР 3D-СЦЕНЫ
   =========================================================

   - vertex shader переводит вершины модели из локальных координат в clip-space;
   - fragment shader считает цвет пикселя по текстуре, базовому цвету и свету;
   - результат НЕ выводится сразу на экран, а сначала сохраняется в sceneTarget.color.

   постобработка начинается не здесь, а после того, как сцена уже стала 2D-текстурой.
   То есть Bloom/Vignette/Grain/DOF/LUT работают не с вершинами модели, а с пикселями готового кадра.
*/

// Vertex shader 3D-сцены: работает с вершинами OBJ-моделей.
const sceneVS = `#version 300 es
// Входные данные одной вершины из OBJ-модели.
in vec3 aPosition;   // координата вершины v
in vec3 aNormal;     // нормаль вершины vn, нужна для освещения
in vec2 aTexCoord;   // текстурная координата vt

// Матрицы, которые задаются из JavaScript перед отрисовкой каждого объекта.
uniform mat4 uProjection;    // перспективная проекция камеры
uniform mat4 uView;          // положение и направление камеры
uniform mat4 uModel;         // позиция, поворот и масштаб конкретной модели
uniform mat3 uNormalMatrix;  // матрица для корректного поворота нормалей

// Данные, которые передаются во фрагментный шейдер после интерполяции по треугольнику.
out vec3 vWorldPosition;
out vec3 vNormal;
out vec2 vTexCoord;

void main() {
  // Переводим вершину из локальных координат модели в мировые координаты сцены.
  vec4 world = uModel * vec4(aPosition, 1.0);

  // Эти значения нужны fragment shader для расчёта света и текстуры.
  vWorldPosition = world.xyz;
  vNormal = normalize(uNormalMatrix * aNormal);
  vTexCoord = aTexCoord;

  // Финальная позиция вершины на экране: projection * view * model.
  gl_Position = uProjection * uView * world;
}`;


// Fragment shader 3D-сцены: считает цвет каждого пикселя объекта.
const sceneFS = `#version 300 es
precision highp float;

in vec3 vWorldPosition;
in vec3 vNormal;
in vec2 vTexCoord;

uniform sampler2D uTexture;       // процедурная текстура объекта
uniform vec3 uBaseColor;          // основной цвет объекта
uniform vec3 uLightPosition;      // позиция источника света
uniform vec3 uCameraPosition;     // позиция камеры для блика
uniform float uEmissive;          // собственное свечение объекта; помогает Bloom
uniform float uTime;              // время для лёгкой анимации полос на материалах

out vec4 fragColor;

void main() {
  // 1. Берём цвет из текстуры и умножаем на базовый цвет объекта.
  vec3 tex = texture(uTexture, vTexCoord).rgb;
  vec3 base = tex * uBaseColor;

  // 2. Подготавливаем направления для модели освещения Блинна-Фонга.
  vec3 N = normalize(vNormal);
  vec3 L = normalize(uLightPosition - vWorldPosition);
  vec3 V = normalize(uCameraPosition - vWorldPosition);
  vec3 H = normalize(L + V);

  // 3. Диффузный свет: чем сильнее нормаль смотрит на источник, тем ярче поверхность.
  float diff = max(dot(N, L), 0.0);

  // 4. Specular-блик: яркая точка от отражения света.
  float spec = pow(max(dot(N, H), 0.0), 64.0);

  // 5. Небольшая временная анимация материала: не отдельный эффект постобработки,
  //    а движение параметра во времени, чтобы сцена не была статичной.
  float stripe = 0.92 + 0.08 * sin((vTexCoord.x + vTexCoord.y + uTime * 0.08) * 28.0);

  // 6. Итоговый цвет сцены. uEmissive делает некоторые объекты ярче,
  //    из-за этого они попадают в bright pass и дают заметный Bloom.
  vec3 color = base * 0.20 + base * diff * 1.05 * stripe + vec3(1.0, 0.92, 0.72) * spec * 0.85 + base * uEmissive;
  fragColor = vec4(color, 1.0);
}`;


/* =========================================================
   5. FULLSCREEN SHADERS ДЛЯ ПОСТОБРАБОТКИ
   ========================================================= */

/* Теория: постобработка работает с готовым кадром как с 2D-текстурой.  */
// Поэтому fullscreen quad занимает весь экран, а fragment shader вызывается для каждого пикселя кадра.

// Fullscreen vertex shader: создаёт UV-координаты для чтения текстур постобработки.
const quadVS = `#version 300 es
in vec2 aPosition;
out vec2 vUv;
void main() {
  vUv = aPosition * 0.5 + 0.5;
  gl_Position = vec4(aPosition, 0.0, 1.0);
}`;


/* ---------- BLOOM: свечение ярких областей ----------
Идея эффекта:
Bloom имитирует свечение ярких объектов, как в камере или человеческом глазу.
Очень яркий свет визуально "растекается" вокруг источника.

В коде Bloom делается в 3 шага:

brightFS — bright pass:
    берёт готовую сцену из uScene;
    считает яркость пикселя через dot(color, vec3(...));
    если яркость выше uThreshold, пиксель остаётся;
    если ниже порога, пиксель становится чёрным.
    Так получается маска только ярких областей.
blurFS — Gaussian blur:
    размывает bright-mask;
    сначала по горизонтали: uDirection = vec2(1, 0);
    потом по вертикали: uDirection = vec2(0, 1);
    такой подход называется separable blur;
    несколько повторов blur делают свечение шире и мягче.
compositeFS — финальное сложение:
    размытая bloom-текстура приходит как uBloom;
    если uBloomOn включён, она добавляется к цвету сцены:
    color += texture(uBloom, vUv).rgb * uBloomStrength;

Главные переменные:
uThreshold — порог яркости для bright pass;
uBloom — размытая bright-mask;
uBloomOn — включает/выключает Bloom;
uBloomStrength — сила свечения с ползунка;
uEmissive — яркость объекта в sceneFS, помогает объекту попасть в Bloom.
*/

// Bright pass: оставляет только яркие пиксели, из которых потом строится Bloom.
const brightFS = `#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uScene;
uniform float uThreshold;
out vec4 fragColor;
void main() {
  vec3 color = texture(uScene, vUv).rgb; // цвет пикселя из сцены
  float brightness = dot(color, vec3(0.2126, 0.7152, 0.0722)); // яркость пикселя

  // Яркие пиксели остаются, тёмные становятся чёрными.
  fragColor = brightness > uThreshold ? vec4(color, 1.0) : vec4(0.0, 0.0, 0.0, 1.0);
}`;


// Blur pass: размывает bright texture, чтобы свечение стало мягким.
const blurFS = `#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uImage;
uniform vec2 uTexel;
uniform vec2 uDirection;
out vec4 fragColor;
void main() {
  // Разделяемый Gaussian blur:
  // один проход размывает по X, второй — по Y.
  // c — накопленная сумма цветов центрального пикселя и соседей.
  vec3 c = texture(uImage, vUv).rgb * 0.227027;

  // Чем дальше сосед от центра, тем меньше его вес.
  c += texture(uImage, vUv + uDirection * uTexel * 1.0).rgb * 0.1945946;
  c += texture(uImage, vUv - uDirection * uTexel * 1.0).rgb * 0.1945946;
  c += texture(uImage, vUv + uDirection * uTexel * 2.0).rgb * 0.1216216;
  c += texture(uImage, vUv - uDirection * uTexel * 2.0).rgb * 0.1216216;
  c += texture(uImage, vUv + uDirection * uTexel * 3.0).rgb * 0.054054;
  c += texture(uImage, vUv - uDirection * uTexel * 3.0).rgb * 0.054054;
  c += texture(uImage, vUv + uDirection * uTexel * 4.0).rgb * 0.016216;
  c += texture(uImage, vUv - uDirection * uTexel * 4.0).rgb * 0.016216;

  fragColor = vec4(c, 1.0);
}`;


/* ---------- COMPOSITE PASS: финальная сборка всех эффектов ----------

Composite shader — это главный shader постобработки.
Он работает уже не с 3D-вершинами, а с готовым изображением сцены.

На вход он получает:

uScene — цветной кадр 3D-сцены;
uBloom — размытое свечение для Bloom;
uDepth — depth texture для Depth of Field;
uLut — LUT-текстуру для Color Grading.

Внутри compositeFS применяются:

DOF — размытие пикселей вне фокуса;
Bloom — добавление свечения;
LUT — цветокоррекция;
Vignette — затемнение краёв;
Grain — шум/зерно;
tone mapping и gamma correction.

Порядок важен:
сначала формируется цвет с DOF, затем добавляется Bloom,
затем меняется цвет через LUT, потом затемняются края и добавляется Grain.
*/

// Composite pass: собирает финальный кадр из сцены и всех эффектов.
const compositeFS = `#version 300 es
precision highp float;
in vec2 vUv;

// Входные текстуры постобработки.
uniform sampler2D uScene;   // готовый цветной кадр 3D-сцены из FBO
uniform sampler2D uBloom;   // размытая bright-mask для свечения
uniform sampler2D uDepth;   // depth texture: нужна для Depth of Field
uniform sampler2D uLut;     // LUT-таблица цветокоррекции, упакованная в 2D-текстуру

// Переключатели эффектов из правой панели.
uniform bool uBloomOn;
uniform bool uVignetteOn;
uniform bool uGrainOn;
uniform bool uDofOn;
uniform bool uLutOn;

// Интенсивности эффектов из слайдеров.
uniform float uBloomStrength;
uniform float uVignetteStrength;
uniform float uGrainStrength;
uniform float uDofStrength;
uniform float uLutStrength;

// Параметры DOF, разрешения и времени.
uniform float uFocusDepth;   // глубина выбранного объекта, на котором держим фокус
uniform vec2 uResolution;    // внутреннее разрешение FBO; меняется при adaptive quality
uniform float uTime;         // время нужно для анимации grain

out vec4 fragColor;



// ---------- GRAIN: зерно / шум изображения ----------
// Grain имитирует шум камеры или плёночное зерно.
// Это небольшие случайные изменения яркости пикселей.
// В GLSL нет обычного random(), поэтому используется псевдослучайная формула:
// dot -> sin -> fract.
// На вход rnd() получает координату пикселя, а возвращает число примерно от 0 до 1.
// В main() к координате добавляется uTime, поэтому шум меняется каждый кадр.
// Главные переменные:
// - uGrainOn — включает/выключает Grain;
// - uGrainStrength — сила шума;
// - uResolution — размер FBO, чтобы шум был привязан к пикселям;
// - uTime — время, делает шум живым.

// Псевдослучайная функция для Film Grain.
// В GLSL нет обычного random(), поэтому координаты пикселя превращаются в число 0..1
// через dot -> sin -> fract. uTime дальше меняет зерно от кадра к кадру.


float rnd(vec2 p) {
  return fract(sin(dot(p, vec2(12.9898,78.233))) * 43758.5453);
}



// ---------- COLOR GRADING: цветокоррекция через LUT ----------
// LUT = Look-Up Table, то есть таблица замены цвета.
// Исходный RGB-цвет пикселя используется как координата в таблице,
// а из LUT берётся новый RGB-цвет.
//
// В проекте используется 3D LUT 16x16x16.
// Но WebGL читает обычные 2D-текстуры, поэтому LUT упакована в PNG 256x16.
//
// Принцип упаковки:
// - R выбирает X внутри одного слоя;
// - G выбирает Y;
// - B выбирает номер слоя;
// - между двумя соседними B-слоями делается mix(), чтобы не было ступенек.
//
// Как работает lutSample(color):
// 1) получает текущий RGB-цвет пикселя;
// 2) clamp ограничивает цвет диапазоном [0; 1];
// 3) по B выбираются два соседних LUT-среза;
// 4) по R и G выбирается позиция внутри среза;
// 5) из uLut читаются два цвета;
// 6) mix смешивает их по дробной части B.
//
// Главные переменные:
// - uLutOn — включает/выключает LUT;
// - uLutStrength — сила цветокоррекции;
// - uLut — LUT-текстура;
// - size — размер LUT по одной оси, здесь 16.


vec3 lutSample(vec3 color) {
  // Color Grading LUT.
  // RGB-цвет пикселя используется как координата в таблице цветов.
  // 3D LUT 16x16x16 упакована в 2D PNG 256x16:
  // R выбирает X внутри среза, G выбирает Y, B выбирает номер среза.

  float size = 16.0; // размер LUT по одной оси: 16 уровней R/G/B
  color = clamp(color, 0.0, 1.0); // LUT читается только в диапазоне [0;1]

  float b = color.b * (size - 1.0);      // координата по B: от 0 до 15
  float s0 = floor(b);                   // нижний B-срез
  float s1 = min(s0 + 1.0, size - 1.0);  // следующий B-срез, максимум 15
  float t = fract(b);                    // доля смешивания между s0 и s1

  float x0 = (s0 * size + color.r * (size - 1.0) + 0.5) / (size * size);
  // x0 — X в PNG для нижнего B-среза.
  // +0.5 берёт центр LUT-пикселя, а не границу.

  float x1 = (s1 * size + color.r * (size - 1.0) + 0.5) / (size * size);
  // x1 — X в PNG для следующего B-среза.

  float y = (color.g * (size - 1.0) + 0.5) / size;
  // y — Y в PNG, выбирается зелёным каналом.

  return mix(texture(uLut, vec2(x0, y)).rgb, texture(uLut, vec2(x1, y)).rgb, t);
  // mix плавно смешивает два соседних B-среза, чтобы не было ступенек.
}



// ---------- DEPTH OF FIELD: глубина резкости с фокусом на объекте ----------
// DOF имитирует работу камеры:
// объект на фокусной глубине остаётся резким,
// а объекты ближе или дальше этой глубины размываются.
//
// Важно:
// DOF не знает "имя объекта" напрямую.
// Он работает по depth texture, то есть по глубине каждого пикселя.
// Пользователь выбирает объект в UI, JavaScript считает глубину этого объекта,
// а shader сравнивает глубину каждого пикселя с этой фокусной глубиной.
//
// Как работает цепочка:
// 1) В UI выбирается объект focusObject: Boulder, Snowman, Stove или Wall.
// 2) В render() этот объект находится в sceneObjects.
// 3) getObjectDepth() считает его глубину в формате depth buffer [0; 1].
// 4) compositePass() передаёт эту глубину в shader как uFocusDepth.
// 5) dofColor(uv) берёт depth текущего пикселя из uDepth.
// 6) Чем сильнее depth отличается от uFocusDepth, тем сильнее размытие.
//
// Если используется depth-aware blur:
// - соседние пиксели с сильно другой глубиной смешиваются слабее;
// - это уменьшает ореолы и грязные контуры;
// - объект в фокусе меньше размазывается в фон.
//
// Почему пол может давать размытую полосу:
// - пол тоже записан в depth texture;
// - он уходит в глубину;
// - разные части пола имеют разную глубину;
// - поэтому при сильном DOF часть пола размывается.
//
// Главные переменные:
// - uDofOn — включает/выключает DOF;
// - uDofStrength — сила размытия;
// - uDepth — depth texture сцены;
// - uFocusDepth — глубина выбранного объекта;
// - dofColor() — shader-функция применения DOF.


vec3 dofColor(vec2 uv) {
  // Depth of Field.
  // uDepth хранит глубину каждого пикселя сцены.
  // Пиксели с глубиной около uFocusDepth остаются резкими,
  // а пиксели с другой глубиной усредняются с соседями и становятся размытыми.

  vec3 sharp = texture(uScene, uv).rgb; // резкий цвет текущего пикселя
  if (!uDofOn) return sharp;            // если DOF выключен, размытие не делаем

  float depth = texture(uDepth, uv).r;  // глубина текущего пикселя из depth texture

  // uFocusDepth считается в JavaScript по выбранному объекту из списка Focus.
  float depthDiff = abs(depth - uFocusDepth); // отличие от фокусной глубины

  // focusMask = 0 в зоне фокуса, focusMask = 1 далеко от фокуса.
  // smoothstep делает переход мягким, без резкой границы.
  float focusMask = smoothstep(0.002, 0.040, depthDiff);

  // blur — радиус размытия в UV-координатах.
  // Чем больше depthDiff и uDofStrength, тем сильнее размытие.
  float blur = clamp(focusMask * uDofStrength * 0.014, 0.0, 0.045);
  if (blur < 0.0005) return sharp;

  // dirs — направления вокруг пикселя, из которых берутся соседние сэмплы.
  // Так имитируется круговое размытие линзы.
  vec2 dirs[12] = vec2[12](
    vec2(1,0), vec2(-1,0), vec2(0,1), vec2(0,-1),
    vec2(.707,.707), vec2(-.707,.707), vec2(.707,-.707), vec2(-.707,-.707),
    vec2(1.45,.35), vec2(-1.45,.35), vec2(.35,1.45), vec2(.35,-1.45)
  );

  vec3 sum = sharp * 2.0; // центральный пиксель берётся с повышенным весом
  float w = 2.0;          // сумма весов для усреднения цвета

  for (int i = 0; i < 12; i++) {
    sum += texture(uScene, uv + dirs[i] * blur).rgb;
    w += 1.0;
  }

  return sum / w;
}


void main() {
  // Порядок эффектов важен:
  // DOF -> Bloom -> LUT -> Vignette -> Grain -> tone mapping/gamma.
  vec3 color = dofColor(vUv);

  if (uBloomOn) {
    // Bloom добавляет размытую bright-mask поверх сцены.
    color += texture(uBloom, vUv).rgb * uBloomStrength;
  }


  // ---------- Применение LUT к финальному цвету ----------
  // lutSample(color) возвращает цвет после LUT-таблицы.
  // mix(color, lutSample(color), uLutStrength) плавно смешивает:
  // - исходный цвет сцены;
  // - цвет после LUT.
  //
  // Если uLutStrength = 0, LUT не влияет.
  // Если uLutStrength = 1, берётся полный цвет из LUT.
  // Значения между 0 и 1 дают частичный эффект цветокоррекции.

  if (uLutOn) {
    // LUT меняет цветовую гамму, а uLutStrength регулирует силу изменения.
    color = mix(color, lutSample(color), uLutStrength);
  }


  // ---------- VIGNETTE: затемнение краёв кадра ----------
  // Vignette затемняет края изображения и оставляет центр светлее.
  // Эффект направляет взгляд зрителя к центру сцены.
  //
  // В отличие от Bloom и DOF, Vignette не зависит от моделей.
  // Он зависит только от координаты пикселя на экране.
  //
  // Как работает:
  // - vUv — UV-координата текущего пикселя;
  // - центр экрана — vec2(0.5);
  // - distance(vUv, vec2(0.5)) считает расстояние до центра;
  // - smoothstep делает плавный переход от центра к краям;
  // - color *= v затемняет итоговый цвет.
  //
  // Главные переменные:
  // - uVignetteOn — включает/выключает Vignette;
  // - uVignetteStrength — сила затемнения;
  // - d — расстояние от центра;
  // - v — коэффициент затемнения.

  if (uVignetteOn) {
    // Vignette затемняет края по расстоянию от центра.
    float d = distance(vUv, vec2(0.5));
    float v = 1.0 - smoothstep(0.22, 0.78, d) * uVignetteStrength;
    color *= v;
  }


  // ---------- Применение Grain в финальном цвете ----------
  // rnd() возвращает псевдослучайное значение g в диапазоне примерно [0; 1].
  // Выражение g - 0.5 сдвигает шум в диапазон примерно [-0.5; 0.5],
  // поэтому часть пикселей становится чуть темнее, а часть чуть светлее.
  // uGrainStrength управляет силой этого изменения.
  // uTime делает шум не статичным, а меняющимся каждый кадр.

  if (uGrainOn) {
    // Grain добавляет случайное зерно; uTime меняет шум каждый кадр.
    float g = rnd(vUv * uResolution + uTime * 31.0);
    color += (g - 0.5) * uGrainStrength;
  }


  // Tone mapping сжимает яркие значения после Bloom.
  color = color / (color + vec3(1.0));

  // Gamma correction делает результат корректнее для обычного монитора.
  color = pow(color, vec3(1.0 / 2.2));

  fragColor = vec4(color, 1.0);
}`


const sceneProgram = createProgram(sceneVS, sceneFS);         // 3D-рендер сцены
const brightProgram = createProgram(quadVS, brightFS);        // bright pass для Bloom
const blurProgram = createProgram(quadVS, blurFS);            // blur pass для Bloom
const compositeProgram = createProgram(quadVS, compositeFS);  // финальная постобработка



/* =========================================================
   6. GEOMETRY: QUAD, OBJ PARSER, TEXTURES
   ========================================================= */

/* Теория: данные модели передаются на GPU через VBO/VAO  */
// OBJ хранит v/vn/vt/f. Парсер превращает их в плоские массивы.
// VAO запоминает, какие буферы подключены к атрибутам shader.

// Создаёт fullscreen quad для postprocess-pass.
function createQuadVao(program) {
  const vao = gl.createVertexArray();
  const buffer = gl.createBuffer();
  const loc = gl.getAttribLocation(program, 'aPosition');
  gl.bindVertexArray(vao);
  gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1, 1,-1, -1,1, 1,1]), gl.STATIC_DRAW);
  gl.enableVertexAttribArray(loc);
  gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);
  gl.bindVertexArray(null);
  return vao;
}

const quadVao = createQuadVao(compositeProgram);

function parseOBJ(text) {
  // Простой OBJ-парсер: читает v, vn, vt, f. Если vt нет — генерирует UV из координат.
  const positions = [];
  const normals = [];
  const texcoords = [];
  const outP = [];
  const outN = [];
  const outT = [];

  function idx(token, length) {
    if (!token) return undefined;
    const i = parseInt(token, 10);
    return i < 0 ? length + i : i - 1;
  }

  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const p = line.split(/\s+/);
    if (p[0] === 'v') positions.push([+p[1], +p[2], +p[3]]);
    else if (p[0] === 'vn') normals.push(vec3Normalize([+p[1], +p[2], +p[3]]));
    else if (p[0] === 'vt') texcoords.push([+p[1], +p[2]]);
    else if (p[0] === 'f') {
      const verts = p.slice(1);
      for (let i = 1; i < verts.length - 1; i++) {
        for (const v of [verts[0], verts[i], verts[i + 1]]) {
          const c = v.split('/');
          const pi = idx(c[0], positions.length);
          const ti = idx(c[1], texcoords.length);
          const ni = idx(c[2], normals.length);
          const pos = positions[pi] || [0, 0, 0];
          const nor = normals[ni] || vec3Normalize(pos);
          const uv = texcoords[ti] || [pos[0] * 0.35 + 0.5, pos[1] * 0.35 + 0.5];
          outP.push(pos[0], pos[1], pos[2]);
          outN.push(nor[0], nor[1], nor[2]);
          outT.push(uv[0], uv[1]);
        }
      }
    }
  }

  let min = [Infinity, Infinity, Infinity];
  let max = [-Infinity, -Infinity, -Infinity];
  for (let i = 0; i < outP.length; i += 3) {
    min[0] = Math.min(min[0], outP[i]); min[1] = Math.min(min[1], outP[i+1]); min[2] = Math.min(min[2], outP[i+2]);
    max[0] = Math.max(max[0], outP[i]); max[1] = Math.max(max[1], outP[i+1]); max[2] = Math.max(max[2], outP[i+2]);
  }
  const center = [(min[0]+max[0])/2, (min[1]+max[1])/2, (min[2]+max[2])/2];
  const extent = Math.max(max[0]-min[0], max[1]-min[1], max[2]-min[2]) || 1;
  return { positions: outP, normals: outN, texcoords: outT, center, extent };
}

function createMesh(objText) {
  const data = parseOBJ(objText);
  const vao = gl.createVertexArray();
  gl.bindVertexArray(vao);

  function attrib(name, values, size) {
    const loc = gl.getAttribLocation(sceneProgram, name);
    const buffer = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(values), gl.STATIC_DRAW);
    gl.enableVertexAttribArray(loc);
    gl.vertexAttribPointer(loc, size, gl.FLOAT, false, 0, 0);
  }

  attrib('aPosition', data.positions, 3);
  attrib('aNormal', data.normals, 3);
  attrib('aTexCoord', data.texcoords, 2);
  gl.bindVertexArray(null);
  return { vao, count: data.positions.length / 3, center: data.center, extent: data.extent };
}

function createCheckerTexture(colorA, colorB) {
  // Процедурная текстура 64x64. Не нужны внешние картинки, поэтому нет CORS-проблем.
  const size = 64;
  const pixels = new Uint8Array(size * size * 4);
  for (let y = 0; y < size; y++) {
    for (let x = 0; x < size; x++) {
      const check = ((x >> 4) + (y >> 4)) % 2;
      const c = check ? colorA : colorB;
      const i = (y * size + x) * 4;
      pixels[i] = c[0]; pixels[i+1] = c[1]; pixels[i+2] = c[2]; pixels[i+3] = 255;
    }
  }
  const tex = gl.createTexture();
  gl.bindTexture(gl.TEXTURE_2D, tex);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, size, size, 0, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  gl.generateMipmap(gl.TEXTURE_2D);
  gl.bindTexture(gl.TEXTURE_2D, null);
  return tex;
}

function createLutTexture() {
  // Резервная LUT 16x16x16, упакованная в 2D-текстуру 256x16.
  // Она используется только если PNG-файл LUT не загрузился.
  const size = 16;
  const w = size * size;
  const h = size;
  const pixels = new Uint8Array(w * h * 4);
  for (let b = 0; b < size; b++) {
    for (let g = 0; g < size; g++) {
      for (let r = 0; r < size; r++) {
        let R = r / (size - 1), G = g / (size - 1), B = b / (size - 1);
        const lum = R * 0.2126 + G * 0.7152 + B * 0.0722;
        R = clamp(R * 1.08 + lum * 0.04, 0, 1);
        G = clamp(G * 1.02 + lum * 0.02, 0, 1);
        B = clamp(B * 0.92 + (1.0 - lum) * 0.08, 0, 1);
        const x = b * size + r;
        const y = g;
        const i = (y * w + x) * 4;
        pixels[i] = Math.round(R * 255);
        pixels[i+1] = Math.round(G * 255);
        pixels[i+2] = Math.round(B * 255);
        pixels[i+3] = 255;
      }
    }
  }
  const tex = gl.createTexture();
  gl.bindTexture(gl.TEXTURE_2D, tex);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, w, h, 0, gl.RGBA, gl.UNSIGNED_BYTE, pixels);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  return tex;
}


async function loadLutTexture() {
  // Основная LUT-текстура
  // teal-orange grade: тени чуть уходят в сине-зелёный, свет — в тёплый оранжевый.
  const url = './assets/luts/teal_orange_lut_16.png';
  const image = new Image();
  image.src = url;
  await new Promise((resolve, reject) => {
    image.onload = resolve;
    image.onerror = () => reject(new Error('Не удалось загрузить LUT-текстуру: ' + url));
  });

  const tex = gl.createTexture();
  gl.bindTexture(gl.TEXTURE_2D, tex);
  gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, false);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, image);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  gl.bindTexture(gl.TEXTURE_2D, null);
  return tex;
}



/* =========================================================
   7. FBO ДЛЯ РЕНДЕРА В ТЕКСТУРУ
   ========================================================= */

/* Теория: FBO — framebuffer object  */
// FBO позволяет рисовать кадр не на экран, а в текстуру.
// Потом эта текстура используется как вход для Bloom, DOF, LUT и других эффектов.

function createColorTexture(width, height) {
  const tex = gl.createTexture();
  gl.bindTexture(gl.TEXTURE_2D, tex);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA8, width, height, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  return tex;
}

function createDepthTexture(width, height) {
  const tex = gl.createTexture();
  gl.bindTexture(gl.TEXTURE_2D, tex);
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.DEPTH_COMPONENT24, width, height, 0, gl.DEPTH_COMPONENT, gl.UNSIGNED_INT, null);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
  return tex;
}

function createFramebuffer(width, height, withDepth = false) {
  const fbo = gl.createFramebuffer();
  const color = createColorTexture(width, height);
  const depth = withDepth ? createDepthTexture(width, height) : null;
  gl.bindFramebuffer(gl.FRAMEBUFFER, fbo);
  gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, color, 0);
  if (depth) gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.DEPTH_ATTACHMENT, gl.TEXTURE_2D, depth, 0);
  const status = gl.checkFramebufferStatus(gl.FRAMEBUFFER);
  if (status !== gl.FRAMEBUFFER_COMPLETE) throw new Error('FBO incomplete: ' + status);
  gl.bindFramebuffer(gl.FRAMEBUFFER, null);
  return { fbo, color, depth, width, height };
}

let sceneTarget = null;
let brightTarget = null;
let blurTargetA = null;
let blurTargetB = null;
let targetW = 0;
let targetH = 0;
let qualityScale = 1.0;

function resizeTargets() {
  const dpr = Math.min(window.devicePixelRatio || 1, 2);
  const displayW = Math.max(320, Math.floor(canvas.clientWidth * dpr));
  const displayH = Math.max(220, Math.floor(canvas.clientHeight * dpr));
  canvas.width = displayW;
  canvas.height = displayH;

  const w = Math.max(160, Math.floor(displayW * qualityScale));
  const h = Math.max(120, Math.floor(displayH * qualityScale));
  if (w === targetW && h === targetH) return;
  targetW = w; targetH = h;
  sceneTarget = createFramebuffer(w, h, true);
  brightTarget = createFramebuffer(w, h, false);
  blurTargetA = createFramebuffer(w, h, false);
  blurTargetB = createFramebuffer(w, h, false);
}



/* =========================================================
   8. СЦЕНА
   ========================================================= */

/*  Теория: сцена сначала рендерится как обычная 3D-картинка  */
// Камера, свет, пол и OBJ-модели дают исходный кадр. Постобработка начнётся после drawScene().

const CAMERA_POSITION = [0, 1.8, 7.2]; // Где менять камеру: дальше/ближе меняй Z.
const CAMERA_TARGET = [0, 0.85, 0];
const LIGHT_POSITION = [2.6, 4.0, 3.2];

function createFloorObj() {
  // Учебный пол под объектами. Это обычная плоскость из двух треугольников.
  // Нужен, чтобы 3D-сцена выглядела как сцена, а не как набор моделей в пустоте.
  return `
o Floor
v -4.5 0.0 -2.8
v  4.5 0.0 -2.8
v  4.5 0.0  2.8
v -4.5 0.0  2.8
vn 0.0 1.0 0.0
vt 0.0 0.0
vt 4.0 0.0
vt 4.0 3.0
vt 0.0 3.0
f 1/1/1 2/2/1 3/3/1
f 1/1/1 3/3/1 4/4/1
`;
}

const textures = {
  orange: createCheckerTexture([255, 139, 34], [255, 206, 72]),
  snow: createCheckerTexture([235, 248, 255], [170, 210, 255]),
  red: createCheckerTexture([255, 85, 60], [125, 30, 30]),
  blue: createCheckerTexture([70, 170, 255], [35, 70, 150]),
  lut: createLutTexture(),
};

const MODEL_SOURCES = [
  {
    name: 'Boulder',
    url: './models/boulder/model.obj',
    position: [-2.25, 0.15, 1.45],
    visibleHeight: 1.45,
    baseColor: [1.25, 1.05, 0.82],
    texture: textures.orange,
    emissive: 0.75,
    rot: 0.22,
  },
  {
    name: 'Snowman',
    url: './models/snowman/model.obj',
    position: [-0.75, 0.0, 0.15],
    visibleHeight: 2.15,
    baseColor: [0.94, 1.0, 1.15],
    texture: textures.snow,
    emissive: 0.20,
    rot: -0.18,
  },
  {
    name: 'Stove',
    url: './models/stove/model.obj',
    position: [0.95, 0.0, -1.25],
    visibleHeight: 1.65,
    baseColor: [1.35, 0.42, 0.30],
    texture: textures.red,
    emissive: 0.65,
    rot: 0.14,
  },
  {
    name: 'Wall',
    url: './models/wall/brick_panel.obj',
    position: [2.45, 0.45, -2.75],
    visibleHeight: 2.05,
    baseColor: [0.48, 0.90, 1.55],
    texture: textures.blue,
    emissive: 0.80,
    rot: 0.05,
  },
];

let sceneObjects = [];

async function loadTextFile(url) {
  // Загружаем именно OBJ-файлы из папки models.
  // Важно: проект нужно открывать через Live Server / локальный сервер,
  // потому что fetch() обычно не читает локальные файлы при запуске через file://.
  const response = await fetch(url);
  if (!response.ok) {
    throw new Error(`Не удалось загрузить ${url}: HTTP ${response.status}`);
  }
  return response.text();
}

function populateFocusSelect(objects) {
  // Список фокуса DOF берётся из реально загруженных моделей,
  ui.focusObject.innerHTML = '';
  for (const obj of objects.filter(o => o.name !== 'Floor')) {
    const option = document.createElement('option');
    option.value = obj.name;
    option.textContent = obj.name;
    if (obj.name === 'Snowman') option.selected = true;
    ui.focusObject.appendChild(option);
  }
}

async function buildSceneObjects() {
  // Здесь собирается сцена из файлов models/.../*.obj, которые лежат в проекте.
  // Старые JS-файлы с встроенными моделями больше не используются.
  const floor = createMesh(createFloorObj());
  const objects = [
    { name: 'Floor', mesh: floor, position: [0.0, -0.72, 0.15], scale: 1.0, baseColor: [0.42, 0.46, 0.54], texture: textures.blue, emissive: 0.02, rot: 0.0 },
  ];

  for (const source of MODEL_SOURCES) {
    const objText = await loadTextFile(source.url);
    const mesh = createMesh(objText);
    objects.push({
      name: source.name,
      mesh,
      position: source.position,
      scale: source.visibleHeight / mesh.extent,
      baseColor: source.baseColor,
      texture: source.texture,
      emissive: source.emissive,
      rot: source.rot,
    });
  }

  populateFocusSelect(objects);
  return objects;
}

function getObjectDepth(obj, viewMatrix, projectionMatrix) {
  // Глубина для DOF-фокуса должна быть в том же виде, что и texture(uDepth).r.
  // Поэтому считаем не линейное расстояние до камеры, а именно depth-buffer value:
  // world -> view -> clip -> NDC -> диапазон 0..1.
  const viewPos = mat4TransformPoint(viewMatrix, obj.position);
  const clipPos = mat4TransformPoint(projectionMatrix, viewPos);
  const ndcZ = clipPos[2] / clipPos[3];
  return clamp(ndcZ * 0.5 + 0.5, 0.0, 1.0);
}


function drawScene(time) {
  // Рисует обычную 3D-сцену в offscreen FBO sceneTarget.
  // На экран она пока НЕ выводится: сначала кадр сохраняется в texture,
  // чтобы потом использовать его в постобработке.

  const aspect = sceneTarget.width / sceneTarget.height;
  // aspect — соотношение сторон FBO.
  // Нужно, чтобы перспектива не растягивала изображение по X/Y.

  const projection = mat4Perspective(mat4Identity(), Math.PI / 3.2, aspect, 0.1, 100);
  // projection — матрица перспективной камеры.
  // Она делает дальние объекты меньше, а ближние больше.
  // 0.1 — near plane, 100 — far plane.

  const view = mat4LookAt(mat4Identity(), CAMERA_POSITION, CAMERA_TARGET, [0, 1, 0]);
  // view — матрица камеры.
  // Она задаёт, откуда камера смотрит, куда смотрит и где направление "вверх".

  gl.bindFramebuffer(gl.FRAMEBUFFER, sceneTarget.fbo);
  // Включаем FBO сцены.
  // Теперь WebGL рисует не на экран, а в sceneTarget.color и sceneTarget.depth.

  gl.viewport(0, 0, sceneTarget.width, sceneTarget.height);
  // Задаём область рендера равной размеру FBO.

  gl.enable(gl.DEPTH_TEST);
  // Включаем depth test.
  // Он нужен, чтобы ближние треугольники перекрывали дальние.

  gl.clearColor(0.025, 0.035, 0.055, 1);
  // Цвет очистки фона сцены: тёмный сине-серый.

  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
  // Очищаем цветовой буфер и буфер глубины перед новым кадром.

  gl.useProgram(sceneProgram);
  // Включаем shader program для обычного 3D-рендера объектов.

  gl.uniformMatrix4fv(gl.getUniformLocation(sceneProgram, 'uProjection'), false, projection);
  // Передаём projection matrix в vertex shader.

  gl.uniformMatrix4fv(gl.getUniformLocation(sceneProgram, 'uView'), false, view);
  // Передаём view matrix в vertex shader.

  gl.uniform3fv(gl.getUniformLocation(sceneProgram, 'uLightPosition'), LIGHT_POSITION);
  // Передаём позицию источника света во fragment shader.

  gl.uniform3fv(gl.getUniformLocation(sceneProgram, 'uCameraPosition'), CAMERA_POSITION);
  // Передаём позицию камеры.
  // Она нужна для расчёта specular-блика.

  gl.uniform1f(gl.getUniformLocation(sceneProgram, 'uTime'), time);
  // Передаём время.
  // Оно используется для лёгкой анимации материала в sceneFS.

  const moveModels = ui.modelMotionToggle ? ui.modelMotionToggle.checked : true;
  // moveModels показывает, включено ли вращение моделей.
  // Если чекбокса нет, по умолчанию вращение включено.

  for (const obj of sceneObjects) {
    // Каждый объект сцены рисуется отдельно.
    // Для каждого объекта задаются своя model matrix, цвет, текстура и VAO.

    let model = mat4Identity();
    // model — матрица модели.
    // Начинаем с единичной матрицы, которая пока ничего не меняет.

    mat4Translate(model, model, obj.position);
    // Переносим объект в его позицию на сцене.

    // Отдельный чекбокс "Движение моделей":
    // если включён — объект вращается,
    // если выключен — объект остаётся неподвижным.
    mat4RotateY(model, model, moveModels ? time * obj.rot : 0.0);

    mat4Scale(model, model, [obj.scale, obj.scale, obj.scale]);
    // Масштабируем модель.
    // obj.scale заранее рассчитан так, чтобы разные OBJ были нормального размера.

    mat4Translate(model, model, [-obj.mesh.center[0], -obj.mesh.center[1], -obj.mesh.center[2]]);
    // Центрируем OBJ-модель.
    // У разных OBJ центр может быть не в (0,0,0), поэтому сдвигаем геометрию к origin.

    const normalMatrix = mat3NormalFromMat4(model);
    // normalMatrix нужна для преобразования нормалей.
    // Нормали используются во fragment shader для расчёта освещения.

    gl.uniformMatrix4fv(gl.getUniformLocation(sceneProgram, 'uModel'), false, model);
    // Передаём model matrix текущего объекта в vertex shader.

    gl.uniformMatrix3fv(gl.getUniformLocation(sceneProgram, 'uNormalMatrix'), false, normalMatrix);
    // Передаём normal matrix для корректного поворота нормалей.

    gl.uniform3fv(gl.getUniformLocation(sceneProgram, 'uBaseColor'), obj.baseColor);
    // Передаём базовый цвет объекта.
    // Он умножается на текстуру и тонирует материал.

    gl.uniform1f(gl.getUniformLocation(sceneProgram, 'uEmissive'), obj.emissive);
    // Передаём собственное свечение объекта.
    // Чем оно выше, тем сильнее объект попадает в Bloom.

    gl.activeTexture(gl.TEXTURE0);
    // Выбираем texture unit 0 для текстуры текущего объекта.

    gl.bindTexture(gl.TEXTURE_2D, obj.texture);
    // Привязываем текстуру объекта.

    gl.uniform1i(gl.getUniformLocation(sceneProgram, 'uTexture'), 0);
    // Сообщаем shader, что sampler uTexture должен читать из texture unit 0.

    gl.bindVertexArray(obj.mesh.vao);
    // Включаем VAO текущей модели.
    // VAO хранит привязки position, normal и texcoord.

    gl.drawArrays(gl.TRIANGLES, 0, obj.mesh.count);
    // Рисуем треугольники текущей модели.
    // obj.mesh.count — количество вершин.
  }

  gl.bindVertexArray(null);
  // Отвязываем VAO, чтобы не оставить случайное состояние WebGL.

  return { view, projection };
  // Возвращаем матрицы камеры.
  // Они нужны дальше, чтобы посчитать глубину выбранного объекта для DOF.
}



/* =========================================================
   9. POSTPROCESS PASSES
   ========================================================= */

/*  Теория: pass — один полноэкранный проход shader-а  */
// Пайплайн кадра: drawScene -> brightPass -> blurPass -> compositePass.

function renderFullscreen(program, target, setup) {
  gl.bindFramebuffer(gl.FRAMEBUFFER, target ? target.fbo : null);
  gl.viewport(0, 0, target ? target.width : canvas.width, target ? target.height : canvas.height);
  gl.disable(gl.DEPTH_TEST);
  gl.useProgram(program);
  setup();
  gl.bindVertexArray(quadVao);
  gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  gl.bindVertexArray(null);
}


function brightPass() {
  // Bloom pass 1: bright pass. Оставляем только яркие пиксели сцены.
  // Всё, что темнее threshold, становится чёрным и дальше не даёт свечения.
  renderFullscreen(brightProgram, brightTarget, () => {
    gl.activeTexture(gl.TEXTURE0);
    gl.bindTexture(gl.TEXTURE_2D, sceneTarget.color);
    gl.uniform1i(gl.getUniformLocation(brightProgram, 'uScene'), 0);
    gl.uniform1f(gl.getUniformLocation(brightProgram, 'uThreshold'), 0.72);
  });
}

function blurPass() {
  // 4 пары blur-проходов дают заметное мягкое свечение Bloom.
  let input = brightTarget.color;
  for (let i = 0; i < 4; i++) {
    renderFullscreen(blurProgram, blurTargetA, () => {
      gl.activeTexture(gl.TEXTURE0);
      gl.bindTexture(gl.TEXTURE_2D, input);
      gl.uniform1i(gl.getUniformLocation(blurProgram, 'uImage'), 0);
      gl.uniform2f(gl.getUniformLocation(blurProgram, 'uTexel'), 1 / targetW, 1 / targetH);
      gl.uniform2f(gl.getUniformLocation(blurProgram, 'uDirection'), 1, 0);
    });
    renderFullscreen(blurProgram, blurTargetB, () => {
      gl.activeTexture(gl.TEXTURE0);
      gl.bindTexture(gl.TEXTURE_2D, blurTargetA.color);
      gl.uniform1i(gl.getUniformLocation(blurProgram, 'uImage'), 0);
      gl.uniform2f(gl.getUniformLocation(blurProgram, 'uTexel'), 1 / targetW, 1 / targetH);
      gl.uniform2f(gl.getUniformLocation(blurProgram, 'uDirection'), 0, 1);
    });
    input = blurTargetB.color;
  }
}



/* ---------- АНИМАЦИЯ ПАРАМЕТРОВ: время и интенсивность ----------

Анимация параметров — это изменение силы эффекта со временем.
Здесь двигается не геометрия, а численные значения, которые передаются в shader.

В проекте анимируются:

Bloom;
Grain.

В render(nowMs):

requestAnimationFrame передаёт время в миллисекундах;
time = nowMs * 0.001 переводит его в секунды.

В compositePass(time, focusDepth):

проверяется чекбокс animationToggle;
если он включён, считаются временные множители:
  bloomPulse = 1.0 + sin(time * 1.4) * 0.18;
  grainPulse = 1.0 + sin(time * 7.0) * 0.25;

bloomPulse меняется медленнее, поэтому Bloom плавно пульсирует.
grainPulse меняется быстрее, поэтому шум выглядит живее.

Эти множители умножаются на значения ползунков:

uBloomStrength получает bloomStrength * bloomPulse;
uGrainStrength получает grainStrength * grainPulse.

Главные переменные:
time — текущее время в секундах;
animationToggle — чекбокс включения анимации;
bloomPulse — временный множитель Bloom;
grainPulse — временный множитель Grain;
uTime — время, передаваемое в shader.
*/

function compositePass(time, focusDepth) {
  // Финальный pass: здесь включаются/выключаются все эффекты из UI.
  // Также здесь реализована анимация параметров: Bloom и Grain слегка пульсируют во времени.
  const animated = ui.animationToggle.checked;
  const bloomPulse = animated ? 1.0 + Math.sin(time * 1.4) * 0.18 : 1.0;
  const grainPulse = animated ? 1.0 + Math.sin(time * 7.0) * 0.25 : 1.0;

  renderFullscreen(compositeProgram, null, () => {
    gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, sceneTarget.color);
    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uScene'), 0);
    gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, blurTargetB.color);
    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uBloom'), 1);
    gl.activeTexture(gl.TEXTURE2); gl.bindTexture(gl.TEXTURE_2D, sceneTarget.depth);
    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uDepth'), 2);
    gl.activeTexture(gl.TEXTURE3); gl.bindTexture(gl.TEXTURE_2D, textures.lut);
    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uLut'), 3);

    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uBloomOn'), ui.bloomToggle.checked);
    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uVignetteOn'), ui.vignetteToggle.checked);
    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uGrainOn'), ui.grainToggle.checked);
    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uDofOn'), ui.dofToggle.checked);
    gl.uniform1i(gl.getUniformLocation(compositeProgram, 'uLutOn'), ui.colorGradingToggle.checked);
    gl.uniform1f(gl.getUniformLocation(compositeProgram, 'uBloomStrength'), Number(ui.bloomStrength.value) * bloomPulse);
    gl.uniform1f(gl.getUniformLocation(compositeProgram, 'uVignetteStrength'), Number(ui.vignetteStrength.value));
    gl.uniform1f(gl.getUniformLocation(compositeProgram, 'uGrainStrength'), Number(ui.grainStrength.value) * grainPulse);
    gl.uniform1f(gl.getUniformLocation(compositeProgram, 'uDofStrength'), Number(ui.dofStrength.value));
    gl.uniform1f(gl.getUniformLocation(compositeProgram, 'uLutStrength'), Number(ui.colorGradingStrength.value));
    gl.uniform1f(gl.getUniformLocation(compositeProgram, 'uFocusDepth'), focusDepth);
    gl.uniform2f(gl.getUniformLocation(compositeProgram, 'uResolution'), targetW, targetH);
    gl.uniform1f(gl.getUniformLocation(compositeProgram, 'uTime'), time);
  });
}


/* =========================================================
   10. FPS И АДАПТИВНОЕ КАЧЕСТВО
   ========================================================= */

/*  Теория: adaptive quality уменьшает внутреннее FBO-разрешение  */
// Размер HTML-canvas остаётся тем же, но shader считает меньше пикселей, поэтому FPS растёт.

/* ---------- ADAPTIVE QUALITY: адаптивное качество ----------

Adaptive Quality автоматически меняет внутреннее разрешение рендера.
Важно: меняется не размер HTML-canvas на странице,
а размер offscreen FBO, в который рисуется сцена и постобработка.

Если FPS падает:

уменьшается qualityScale;
FBO становится меньше;
shader обрабатывает меньше пикселей;
кадр считается быстрее.

Если FPS снова высокий:

qualityScale постепенно возвращается к 1.0;
качество возвращается к 100%.

Как работает в коде:

updateFps(dt):

считает средний FPS за короткий промежуток времени;
обновляет currentFps;
выводит FPS в интерфейс.

updateAdaptiveQuality():

если adaptiveQualityToggle выключен, qualityScale = 1.0;
если currentFps < 50, качество уменьшается;
если currentFps > 57, качество увеличивается обратно;
нижний предел качества — 50%.

resizeTargets():

берёт размер canvas;
умножает его на qualityScale;
пересоздаёт sceneTarget, brightTarget, blurTargetA, blurTargetB;
обновляет targetW и targetH.

burnCpu(milliseconds):

создаёт искусственную нагрузку;
нужен только для демонстрации;
позволяет специально просадить FPS и показать работу adaptive quality.

Главные переменные:

currentFps — текущий FPS;
qualityScale — множитель внутреннего разрешения;
adaptiveQualityToggle — чекбокс adaptive quality;
targetW, targetH — размер FBO;
fpsLoad — искусственная нагрузка.
*/

let lastTime = 0;
let fpsAccum = 0;
let fpsFrames = 0;
let currentFps = 60;

function burnCpu(milliseconds) {
  // Учебная искусственная нагрузка для демонстрации adaptive quality.
  // У пользователя обычно FPS держится 60 из-за requestAnimationFrame и VSync,
  // поэтому обычная сцена не всегда просаживает FPS. Этот ползунок намеренно
  // занимает CPU на несколько миллисекунд в каждом кадре, чтобы FPS упал,
  // а алгоритм адаптивного качества начал снижать внутреннее разрешение FBO.
  const ms = Number(milliseconds) || 0;
  if (ms <= 0) return;
  const start = performance.now();
  while (performance.now() - start < ms) {
    // Пустой цикл. Для лабораторной это нормально: он нужен только для показа просадки FPS.
  }
}

function updateFps(dt) {
  fpsAccum += dt;
  fpsFrames++;
  if (fpsAccum >= 0.5) {
    currentFps = Math.round(fpsFrames / fpsAccum);
    fpsAccum = 0;
    fpsFrames = 0;
    ui.fpsInfo.textContent = String(currentFps);
  }
}

function updateAdaptiveQuality() {
  // Если FPS низкий — уменьшаем внутреннее разрешение FBO.
  // Если FPS снова высокий — возвращаем качество.
  if (!ui.adaptiveQualityToggle.checked) {
    qualityScale = 1.0;
    return;
  }
  if (currentFps < 50) qualityScale = Math.max(0.50, qualityScale - 0.06);
  else if (currentFps > 57) qualityScale = Math.min(1.0, qualityScale + 0.03);
}



/* =========================================================
   11. MAIN LOOP
   ========================================================= */

/* Теория: requestAnimationFrame запускает render перед каждым кадром  */
// Внутри render обновляется время, рисуется сцена, проходят Bloom/DOF/LUT и обновляется UI.

function render(nowMs) {
  const time = nowMs * 0.001;
  let dt = time - lastTime;
  lastTime = time;
  dt = clamp(dt, 0, 0.05);

  burnCpu(ui.fpsLoad ? ui.fpsLoad.value : 0);

  updateFps(dt);
  updateAdaptiveQuality();
  resizeTargets();

  const matrices = drawScene(time);
  brightPass();
  blurPass();

  const focusName = ui.focusObject.value;
  const focusObject = sceneObjects.find(o => o.name === focusName) || sceneObjects[1];
  const focusDepth = getObjectDepth(focusObject, matrices.view, matrices.projection);
  compositePass(time, focusDepth);

  ui.qualityInfo.textContent = Math.round(qualityScale * 100) + '%';
  ui.fboInfo.textContent = `${targetW}×${targetH}`;
  ui.focusInfo.textContent = focusName;
  if (ui.loadInfo && ui.fpsLoad) ui.loadInfo.textContent = `${ui.fpsLoad.value} ms`;

  requestAnimationFrame(render);
}

async function startApp() {
  try {
    // Загружаем реальную PNG LUT-текстуру из assets/luts.
    // Если файл не загрузится, проект всё равно останется рабочим на резервной процедурной LUT.
    try {
      textures.lut = await loadLutTexture();
    } catch (lutError) {
      console.warn(lutError);
    }

    sceneObjects = await buildSceneObjects();
    requestAnimationFrame(render);
  } catch (error) {
    console.error(error);
    alert(
      'Модели не загрузились. Открой проект через Live Server / локальный сервер, ' +
      'а не двойным кликом по index.html. Подробности смотри в Console.'
    );
  }
}

startApp();


