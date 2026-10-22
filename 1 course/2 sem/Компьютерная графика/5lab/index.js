/*

- Bump mapping: height map не меняет геометрию шара, а меняет нормали освещения.
- Normal mapping: RGB normal map напрямую хранит направление нормали в tangent space.
- Blinn-Phong: цвет пикселя = ambient + diffuse + specular.
- TBN-базис: tangent, bitangent, normal переводят normal map из UV-пространства в мир.

*/

'use strict';

/* ---------- 0. Мини-математика: замена gl-matrix, чтобы проект работал без import ---------- */
const vec3 = {
  create: () => new Float32Array([0, 0, 0]),
  fromValues: (x, y, z) => new Float32Array([x, y, z]),
  subtract(out, a, b) { out[0] = a[0] - b[0]; out[1] = a[1] - b[1]; out[2] = a[2] - b[2]; return out; },
  cross(out, a, b) {
    const ax = a[0], ay = a[1], az = a[2], bx = b[0], by = b[1], bz = b[2];
    out[0] = ay * bz - az * by; out[1] = az * bx - ax * bz; out[2] = ax * by - ay * bx;
    // Возвращаем результат функции вызывающему коду.
    return out;
  },
  dot: (a, b) => a[0] * b[0] + a[1] * b[1] + a[2] * b[2],
  scale(out, a, s) { out[0] = a[0] * s; out[1] = a[1] * s; out[2] = a[2] * s; return out; },
  length: (a) => Math.hypot(a[0], a[1], a[2]),
  normalize(out, a) {
    const len = Math.hypot(a[0], a[1], a[2]);
    // Условие выбирает безопасную ветку выполнения.
    if (len < 0.000001 || !Number.isFinite(len)) { out[0] = 0; out[1] = 1; out[2] = 0; return out; }
    out[0] = a[0] / len; out[1] = a[1] / len; out[2] = a[2] / len;
    // Возвращаем результат функции вызывающему коду.
    return out;
  },
};

// mat4 — операции над матрицами 4x4 для 3D-преобразований.
const mat4 = {
  create: () => new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]),

  perspective(out, fovy, aspect, near, far) {
    const f = 1.0 / Math.tan(fovy / 2.0);
    const nf = 1.0 / (near - far);
    out[0] = f / aspect; out[1] = 0; out[2] = 0; out[3] = 0;
    out[4] = 0; out[5] = f; out[6] = 0; out[7] = 0;
    out[8] = 0; out[9] = 0; out[10] = (far + near) * nf; out[11] = -1;
    out[12] = 0; out[13] = 0; out[14] = 2 * far * near * nf; out[15] = 0;
    // Возвращаем результат функции вызывающему коду.
    return out;
  },

  lookAt(out, eye, center, up) {
    // let-переменная будет изменяться дальше внутри алгоритма.
    let z0 = eye[0] - center[0], z1 = eye[1] - center[1], z2 = eye[2] - center[2];
    // let-переменная будет изменяться дальше внутри алгоритма.
    let len = Math.hypot(z0, z1, z2);
    // Условие выбирает безопасную ветку выполнения.
    if (len === 0) z2 = 1; else { z0 /= len; z1 /= len; z2 /= len; }

    // let-переменная будет изменяться дальше внутри алгоритма.
    let x0 = up[1] * z2 - up[2] * z1;
    // let-переменная будет изменяться дальше внутри алгоритма.
    let x1 = up[2] * z0 - up[0] * z2;
    // let-переменная будет изменяться дальше внутри алгоритма.
    let x2 = up[0] * z1 - up[1] * z0;
    len = Math.hypot(x0, x1, x2);
    // Условие выбирает безопасную ветку выполнения.
    if (len === 0) { x0 = 1; x1 = 0; x2 = 0; } else { x0 /= len; x1 /= len; x2 /= len; }

    const y0 = z1 * x2 - z2 * x1;
    const y1 = z2 * x0 - z0 * x2;
    const y2 = z0 * x1 - z1 * x0;

    out[0] = x0; out[1] = y0; out[2] = z0; out[3] = 0;
    out[4] = x1; out[5] = y1; out[6] = z1; out[7] = 0;
    out[8] = x2; out[9] = y2; out[10] = z2; out[11] = 0;
    out[12] = -(x0 * eye[0] + x1 * eye[1] + x2 * eye[2]);
    out[13] = -(y0 * eye[0] + y1 * eye[1] + y2 * eye[2]);
    out[14] = -(z0 * eye[0] + z1 * eye[1] + z2 * eye[2]);
    out[15] = 1;
    // Возвращаем результат функции вызывающему коду.
    return out;
  },

  translate(out, a, v) {
    const x = v[0], y = v[1], z = v[2];
    // Условие выбирает безопасную ветку выполнения.
    if (out !== a) out.set(a);
    out[12] = a[0] * x + a[4] * y + a[8] * z + a[12];
    out[13] = a[1] * x + a[5] * y + a[9] * z + a[13];
    out[14] = a[2] * x + a[6] * y + a[10] * z + a[14];
    out[15] = a[3] * x + a[7] * y + a[11] * z + a[15];
    // Возвращаем результат функции вызывающему коду.
    return out;
  },

  scale(out, a, v) {
    const x = v[0], y = v[1], z = v[2];
    out[0] = a[0] * x; out[1] = a[1] * x; out[2] = a[2] * x; out[3] = a[3] * x;
    out[4] = a[4] * y; out[5] = a[5] * y; out[6] = a[6] * y; out[7] = a[7] * y;
    out[8] = a[8] * z; out[9] = a[9] * z; out[10] = a[10] * z; out[11] = a[11] * z;
    out[12] = a[12]; out[13] = a[13]; out[14] = a[14]; out[15] = a[15];
    // Возвращаем результат функции вызывающему коду.
    return out;
  },

  rotateX(out, a, rad) {
    const s = Math.sin(rad), c = Math.cos(rad);
    const a10 = a[4], a11 = a[5], a12 = a[6], a13 = a[7];
    const a20 = a[8], a21 = a[9], a22 = a[10], a23 = a[11];
    // Условие выбирает безопасную ветку выполнения.
    if (out !== a) { out[0] = a[0]; out[1] = a[1]; out[2] = a[2]; out[3] = a[3]; out[12] = a[12]; out[13] = a[13]; out[14] = a[14]; out[15] = a[15]; }
    out[4] = a10 * c + a20 * s; out[5] = a11 * c + a21 * s; out[6] = a12 * c + a22 * s; out[7] = a13 * c + a23 * s;
    out[8] = a20 * c - a10 * s; out[9] = a21 * c - a11 * s; out[10] = a22 * c - a12 * s; out[11] = a23 * c - a13 * s;
    // Возвращаем результат функции вызывающему коду.
    return out;
  },

  rotateY(out, a, rad) {
    const s = Math.sin(rad), c = Math.cos(rad);
    const a00 = a[0], a01 = a[1], a02 = a[2], a03 = a[3];
    const a20 = a[8], a21 = a[9], a22 = a[10], a23 = a[11];
    // Условие выбирает безопасную ветку выполнения.
    if (out !== a) { out[4] = a[4]; out[5] = a[5]; out[6] = a[6]; out[7] = a[7]; out[12] = a[12]; out[13] = a[13]; out[14] = a[14]; out[15] = a[15]; }
    out[0] = a00 * c - a20 * s; out[1] = a01 * c - a21 * s; out[2] = a02 * c - a22 * s; out[3] = a03 * c - a23 * s;
    out[8] = a00 * s + a20 * c; out[9] = a01 * s + a21 * c; out[10] = a02 * s + a22 * c; out[11] = a03 * s + a23 * c;
    // Возвращаем результат функции вызывающему коду.
    return out;
  },

  rotateZ(out, a, rad) {
    const s = Math.sin(rad), c = Math.cos(rad);
    const a00 = a[0], a01 = a[1], a02 = a[2], a03 = a[3];
    const a10 = a[4], a11 = a[5], a12 = a[6], a13 = a[7];
    // Условие выбирает безопасную ветку выполнения.
    if (out !== a) { out[8] = a[8]; out[9] = a[9]; out[10] = a[10]; out[11] = a[11]; out[12] = a[12]; out[13] = a[13]; out[14] = a[14]; out[15] = a[15]; }
    out[0] = a00 * c + a10 * s; out[1] = a01 * c + a11 * s; out[2] = a02 * c + a12 * s; out[3] = a03 * c + a13 * s;
    out[4] = a10 * c - a00 * s; out[5] = a11 * c - a01 * s; out[6] = a12 * c - a02 * s; out[7] = a13 * c - a03 * s;
    // Возвращаем результат функции вызывающему коду.
    return out;
  },
};

// mat3 — матрица 3x3 для преобразования нормалей.
const mat3 = {
  create: () => new Float32Array([1, 0, 0, 0, 1, 0, 0, 0, 1]),

  // Матрица нормалей: нужна, чтобы нормали корректно работали после поворота/масштаба модели.
  normalFromMat4(out, a) {
    const a00 = a[0], a01 = a[1], a02 = a[2];
    const a10 = a[4], a11 = a[5], a12 = a[6];
    const a20 = a[8], a21 = a[9], a22 = a[10];
    const b01 = a22 * a11 - a12 * a21;
    const b11 = -a22 * a10 + a12 * a20;
    const b21 = a21 * a10 - a11 * a20;
    // let-переменная будет изменяться дальше внутри алгоритма.
    let det = a00 * b01 + a01 * b11 + a02 * b21;
    // Условие выбирает безопасную ветку выполнения.
    if (Math.abs(det) < 0.000001) { out[0] = 1; out[1] = 0; out[2] = 0; out[3] = 0; out[4] = 1; out[5] = 0; out[6] = 0; out[7] = 0; out[8] = 1; return out; }
    det = 1.0 / det;
    out[0] = b01 * det;
    out[1] = (-a22 * a01 + a02 * a21) * det;
    out[2] = (a12 * a01 - a02 * a11) * det;
    out[3] = b11 * det;
    out[4] = (a22 * a00 - a02 * a20) * det;
    out[5] = (-a12 * a00 + a02 * a10) * det;
    out[6] = b21 * det;
    out[7] = (-a21 * a00 + a01 * a20) * det;
    out[8] = (a11 * a00 - a01 * a10) * det;
    // Возвращаем результат функции вызывающему коду.
    return out;
  },
};


/* ---------- 1. Canvas и WebGL2 ---------- */
const canvas = document.getElementById('glcanvas');
const gl = canvas.getContext('webgl2');
if (!gl) throw new Error('WebGL2 не поддерживается этим браузером.');



/* ---------- 2. UI: ползунки + галочка вращения ---------- */

// Ползунки не рисуют сцену сами: render() каждый кадр читает их текущие значения.
// Хранит ссылки на HTML-элементы ползунков (input range), чтобы потом читать их значения (.value) для изменения параметров сцены в реальном времени.

// ui хранит ссылки на элементы управления из index.html.
const ui = {
  bumpStrength: document.getElementById('bumpStrength'),   // сила рельефа (искажение нормали по карте высот)
  normalStrength: document.getElementById('normalStrength'),  // сила normal-map эффекта
  specularStrength: document.getElementById('specularStrength'),  // интенсивность бликов
  lightX: document.getElementById('lightX'),   // X координата источника света
  lightY: document.getElementById('lightY'),   // Y координата источника света
  lightZ: document.getElementById('lightZ'),   // Z координата источника света
  globalLight: document.getElementById('globalLight'), // общий свет: равномерная подсветка всей сцены
  rotationSpeed: document.getElementById('rotationSpeed'),  // скорость авто-вращения объектов
  shadowStrength: document.getElementById('shadowStrength'),  // прозрачность теней
  autoRotate: null,  // autoRotate: null - будет создан позже чекбокс "включить вращение", который блокирует rotationSpeed если выключен.
};

// Берёт текущее значение ползунка (input.value), преобразует в число. 
// Если ползунка нет на странице - возвращает запасное значение (defaultValue), чтобы код не упал.
function sliderValue(input, defaultValue) {
  return input ? Number(input.value) : defaultValue;
}

// Настраивает HTML-ползунок: устанавливает min, max, step (шаг) и начальное значение. 
function setSlider(input, options) {
  // Проверка: если HTML-элемента нет, функция безопасно выходит.
  if (!input) return;
  // Условие выбирает безопасную ветку выполнения.
  if (options.min !== undefined) input.min = String(options.min);
  if (options.max !== undefined) input.max = String(options.max);
  if (options.step !== undefined) input.step = String(options.step);
  if (options.value !== undefined) input.value = String(options.value);
}

// Привязывает ползунок к текстовому полю рядом: 
// при движении ползунка обновляет текст с его значением (2 знака после запятой если step с точкой, иначе 0).
function bindSliderValue(inputId) {
  const input = document.getElementById(inputId);
  const output = document.getElementById(`${inputId}Value`);
  if (!input || !output) return;
  const update = () => { output.textContent = Number(input.value).toFixed(input.step.includes('.') ? 2 : 0); };
  input.addEventListener('input', update);
  update();
}

// Проверяет режим освещения: общий свет или ручной точечный свет.
function isGlobalLightEnabled() {
  return ui.globalLight ? ui.globalLight.checked === true : true;
}

// Возвращает фиксированную позицию общего света.
// Равномерность достигается не только этой точкой, но и fill-light в fragment shader.
function getGlobalLightPosition() {
  // Общий свет расположен высоко и по центру.
  return [0.0, 6.8, 6.2];
}

// Включает или отключает ручные ползунки Light X/Y/Z.
function setCustomLightSlidersEnabled(enabled) {
  const lightInputs = [ui.lightX, ui.lightY, ui.lightZ];

  // Цикл переключает состояние каждого ползунка света.
  for (const input of lightInputs) {
    if (!input) continue;
    const label = input.closest('label');
    input.disabled = !enabled;
    input.style.opacity = enabled ? '1' : '0.45';
    if (label) label.style.opacity = enabled ? '1' : '0.70';
  }
}

// Настраивает чекбокс общего света и подпись его состояния.
function configureLightModeControls() {
  const output = document.getElementById('globalLightValue');
  if (!ui.globalLight) return;

  const update = () => {
    const globalMode = isGlobalLightEnabled();
    setCustomLightSlidersEnabled(!globalMode);
    if (output) output.textContent = globalMode ? 'везде свет' : 'свои X/Y/Z';
  };

  ui.globalLight.addEventListener('change', update);
  update();
}

// Настраивает все ползунки, стартовые параметры.
// Здесь задаются значения, которые пользователь увидит сразу после запуска.
function configureLaboratoryControls() {
  setSlider(ui.bumpStrength, { min: 0, max: 6, step: 0.05, value: 4.2 });
  setSlider(ui.normalStrength, { min: 0, max: 3, step: 0.05, value: 1.55 });
  setSlider(ui.specularStrength, { min: 0, max: 1.2, step: 0.05, value: 0.55 });
  setSlider(ui.lightX, { min: -6, max: 6, step: 0.1, value: -2.4 });
  setSlider(ui.lightY, { min: 0.8, max: 7, step: 0.1, value: 4.4 });
  setSlider(ui.lightZ, { min: 1, max: 8, step: 0.1, value: 5.0 });
  setSlider(ui.rotationSpeed, { min: 0, max: 1.2, step: 0.02, value: 0.28 });
  setSlider(ui.shadowStrength, { min: 0, max: 0.8, step: 0.01, value: 0.26 });

  // Галочку создаём через JS: если она выключена, объекты стоят неподвижно.
  const rotationLabel = ui.rotationSpeed?.closest('label');
  if (rotationLabel && !document.getElementById('autoRotate')) {
    const label = document.createElement('label');
    label.style.display = 'grid';
    label.style.gridTemplateColumns = '24px 1fr';
    label.style.alignItems = 'center';
    label.style.gap = '10px';
    label.style.fontWeight = '700';
    label.style.marginTop = '2px';

    const checkbox = document.createElement('input');
    checkbox.id = 'autoRotate';
    checkbox.type = 'checkbox';
    checkbox.checked = false;
    checkbox.style.width = '18px';
    checkbox.style.height = '18px';
    checkbox.style.accentColor = '#ff9d26';

    const text = document.createElement('span');
    text.textContent = 'Включить вращение объектов';

    label.appendChild(checkbox);
    label.appendChild(text);
    rotationLabel.parentNode.insertBefore(label, rotationLabel);
    ui.autoRotate = checkbox;

    const updateState = () => {
      ui.rotationSpeed.disabled = !checkbox.checked;
      ui.rotationSpeed.style.opacity = checkbox.checked ? '1' : '0.45';
      rotationLabel.style.opacity = checkbox.checked ? '1' : '0.70';
    };

    checkbox.addEventListener('change', updateState);
    updateState();
  } else {
    ui.autoRotate = document.getElementById('autoRotate');
  }
}


// Инициализация всех ползунков и чекбокса вращения.
configureLaboratoryControls();
// Инициализация переключателя общего/ручного света.
configureLightModeControls();
['bumpStrength', 'normalStrength', 'specularStrength', 'lightX', 'lightY', 'lightZ', 'rotationSpeed', 'shadowStrength'].forEach(bindSliderValue);



/* ---------- 3. Шейдеры: vertex готовит геометрию, fragment считает bump/normal + свет ---------- */

// Vertex shader работает с вершинами, fragment shader — с каждым пикселем объекта.

// Вершинный шейдер: преобразует вершины модели в экранные координаты, 
// вычисляет мировую позицию и передаёт во фрагментный шейдер нормали (преобразованные через uNormalMatrix), 
// UV-координаты и TBN-базис (касательную и бикасательную) для последующего рельефного освещения.

// Касательный вектор — это вектор на поверхности модели, который показывает направление оси U текстуры.
// Бикасательный вектор — это вектор на поверхности модели, который показывает направление второй оси текстуры, то есть оси V.

const vertexShaderSource = `#version 300 es

in vec3 aPosition;   // координата вершины из OBJ
in vec3 aNormal;     // нормаль вершины для освещения
in vec2 aTexCoord;   // UV-координаты для чтения текстур
in vec3 aTangent;    // касательная: направление U на поверхности
in vec3 aBitangent;  // бикасательная: направление V на поверхности

uniform mat4 uProjectionMatrix; // перспектива
uniform mat4 uViewMatrix;       // камера
uniform mat4 uModelMatrix;      // положение/поворот/масштаб объекта
uniform mat3 uNormalMatrix;     // корректное преобразование нормалей

out vec3 vWorldPosition;
out vec3 vNormal;
out vec2 vTexCoord;
out vec3 vTangent;
out vec3 vBitangent;

void main() {
  vec4 worldPosition = uModelMatrix * vec4(aPosition, 1.0);

  vWorldPosition = worldPosition.xyz;
  vTexCoord = aTexCoord;

  // N/T/B передаются во fragment shader: там строится TBN-базис для bump/normal mapping.
  vNormal = normalize(uNormalMatrix * aNormal);
  vTangent = normalize(uNormalMatrix * aTangent);
  vBitangent = normalize(uNormalMatrix * aBitangent);

  gl_Position = uProjectionMatrix * uViewMatrix * worldPosition;
}
`;


// fragment shader
const fragmentShaderSource = `#version 300 es
precision highp float;

in vec3 vWorldPosition;
in vec3 vNormal;
in vec2 vTexCoord;
in vec3 vTangent;
in vec3 vBitangent;

uniform sampler2D uColorTexture;  // цвет объекта
uniform sampler2D uHeightTexture; // grayscale height map для bump mapping
uniform sampler2D uNormalTexture; // RGB normal map для normal mapping

uniform vec3 uLightPosition;
uniform vec3 uCameraPosition;
uniform vec3 uObjectColor;

uniform float uBumpStrength;
uniform float uNormalStrength;
uniform float uSpecularStrength;
uniform float uShadowStrength;

uniform int uGlobalLightEnabled; // 1 = общий свет: яркая равномерная подсветка всей сцены
uniform int uMode; // 0 обычный объект, 1 bump, 2 normal, 3 тень
out vec4 fragColor;

// BUMP MAPPING 
// Создаёт иллюзию рельефа без изменения геометрии.
// Вершины шара не двигаются: меняется только нормаль поверхности для освещения.
// Height map хранит высоту в яркости пикселя: светлее = выше, темнее = ниже.
// По разнице соседних пикселей считаем наклон поверхности и искажаем нормаль.

vec3 applyBumpMapping(vec3 N, vec3 T, vec3 B, vec2 uv) {
  // Берём соседние пиксели height map и считаем градиент высоты.
  float texel = 1.0 / 512.0;
  float leftHeight = texture(uHeightTexture, uv + vec2(-texel, 0.0)).r;
  float rightHeight = texture(uHeightTexture, uv + vec2(texel, 0.0)).r;
  float downHeight = texture(uHeightTexture, uv + vec2(0.0, -texel)).r;
  float upHeight = texture(uHeightTexture, uv + vec2(0.0, texel)).r;

  // Формула из лекции: New_Normal = Normal + U*x_gradient + V*y_gradient.
  // xGradient/yGradient показывают, куда поверхность "наклонена" по текстуре.
  float xGradient = leftHeight - rightHeight;
  float yGradient = downHeight - upHeight;
  
  // uBumpStrength управляет силой рельефа с ползунка.
  float effectiveBumpStrength = uBumpStrength * 1.45;

  // Новая нормаль = исходная нормаль + смещение по касательной T и бикасательной B.
  return normalize(N + T * xGradient * effectiveBumpStrength + B * yGradient * effectiveBumpStrength);
}



// NORMAL MAPPING
// Тоже не меняет геометрию, но берёт нормаль сразу из RGB-текстуры.
// В normal map цвет кодирует направление нормали: R = X, G = Y, B = Z.
// Нормаль хранится в tangent space, поэтому её переводим в мировое пространство через TBN.
// TBN — матрица перехода из tangent space поверхности в мировое пространство.

vec3 applyNormalMapping(vec3 N, vec3 T, vec3 B, vec2 uv) {
  // RGB [0;1] переводится в нормаль [-1;1],  чтобы получить направление нормали.
  // затем переносится из tangent-space через TBN.
  vec3 tangentNormal = texture(uNormalTexture, uv).rgb * 2.0 - 1.0;
  
  // Усиливаем/ослабляем боковое отклонение нормали по X/Y.
  tangentNormal.xy *= uNormalStrength;

  // Нормализуем, чтобы длина нормали снова стала равна 1.
  tangentNormal = normalize(tangentNormal);

  mat3 TBN = mat3(normalize(T), normalize(B), normalize(N));
  
  // Возвращаем нормаль, которую дальше использует Blinn-Phong освещение.
  return normalize(TBN * tangentNormal);
}


// вызывается для каждого пикселя объекта. Здесь решается, какого цвета будет конкретный фрагмент на экране.
void main() {

  // Режим 3 рисует не объект, а мягкую овальную контактную тень.
  if (uMode == 3) {
    // vTexCoord лежит в диапазоне [0;1].
    // Вычитаем 0.5, чтобы центр UV стал в точке (0,0).
    vec2 centeredUv = vTexCoord - vec2(0.5);

    // Считаем расстояние от центра.
    // vec2(1.0, 1.75) растягивает форму, поэтому круг превращается в овал.
    float distanceFromCenter = length(centeredUv * vec2(1.0, 1.75));
    
    // smoothstep делает плавный переход:
    // в центре тень плотная, к краям постепенно исчезает.
    // uShadowStrength — сила тени с ползунка.
    float alpha = smoothstep(0.50, 0.08, distanceFromCenter) * uShadowStrength;
    
    // Цвет тени — чёрный. alpha управляет прозрачностью: 0 = невидимо, 1 = полностью чёрное.
    fragColor = vec4(0.0, 0.0, 0.0, alpha);
    return;
  }

  // Берём цвет из текстуры по UV-координатам.
  // uObjectColor дополнительно тонирует объект.
  vec3 baseColor = texture(uColorTexture, vTexCoord).rgb * uObjectColor;
  
  // Нормаль поверхности.
  vec3 N = normalize(vNormal);  // Она нужна для расчёта света: куда "смотрит" поверхность.
  vec3 T = normalize(vTangent);   // Tangent — направление оси U на текстуре.
  vec3 B = normalize(vBitangent);  // Bitangent — направление оси V на текстуре.

  // uMode == 1 — апельсин. Применяем bump mapping: нормаль изменяется по grayscale height map.
  if (uMode == 1) N = applyBumpMapping(N, T, B, vTexCoord);

  // uMode == 2 — монеты. Применяем normal mapping: нормаль берётся из RGB normal map.
  if (uMode == 2) N = applyNormalMapping(N, T, B, vTexCoord);



  // Blinn-Phong
  //  это модель освещения, которая быстро и красиво имитирует 
  //  фоновый свет, рассеянное освещение и зеркальные блики.
  //  которая считает цвет точки поверхности как сумму трёх частей:
  //  ambient + diffuse + specular.

vec3 L = normalize(uLightPosition - vWorldPosition);  // направление от текущего пикселя к источнику света. По нему считается, насколько свет попадает на поверхность.
  vec3 V = normalize(uCameraPosition - vWorldPosition); // направление от текущего пикселя к камере. Нужно для расчёта блика.
  vec3 H = normalize(L + V);  // half-vector, среднее направление между светом и камерой. Используется в модели Блинна-Фонга для блика.

  // рассеянный свет.
  float diffuse = max(dot(N, L), 0.0); 
  // dot(N, L) показывает угол между нормалью и светом.
  // Если поверхность смотрит на свет — значение большое.
  // Если отвернулась — значение близко к 0.

  // зеркальный блик.
  float specular = pow(max(dot(N, H), 0.0), 56.0) * uSpecularStrength;
  // dot(N, H) показывает, насколько удачно поверхность отражает свет в камеру.
  // Степень 56.0 делает блик маленьким и резким.
  // uSpecularStrength регулируется ползунком.

  // Режим общего света.
  // Он нужен, чтобы вся сцена была видна и не уходила в сильную темноту.
  if (uGlobalLightEnabled == 1) {
    // Общий свет = объект освещается не только одной точкой,
    // но и мягким fill-light со стороны камеры и сверху.
    // Поэтому апельсин, монеты и пол не проваливаются в чёрную тень.
    vec3 topLight = normalize(vec3(0.0, 1.0, 0.35));  // мягкий свет сверху. Он подсвечивает верхние части объектов.
    vec3 cameraFill = normalize(uCameraPosition - vWorldPosition);  // заполняющий свет со стороны камеры. Благодаря ему передняя часть объекта не становится полностью чёрной.
    vec3 sideFill = normalize(vec3(-L.x, 0.55, -L.z));  // дополнительный боковой свет. Он частично компенсирует тёмную сторону от основного источника.

    float topDiffuse = max(dot(N, topLight), 0.0);   // Освещённость от верхнего света.
    float cameraDiffuse = max(dot(N, cameraFill), 0.0);  // Освещённость от света со стороны камеры.
    float sideDiffuse = max(dot(N, sideFill), 0.0);  // Освещённость от бокового заполняющего света.

    // фоновый свет. 
    // Он освещает объект даже там, куда напрямую не попал свет.
    vec3 ambientColor = baseColor * 0.58; 

    //сумма нескольких рассеянных источников света.
    // diffuse — основной свет, остальные компоненты делают сцену равномернее.
    vec3 diffuseColor = baseColor * (diffuse * 0.34 + topDiffuse * 0.20 + cameraDiffuse * 0.18 + sideDiffuse * 0.12);

    // цвет блика.
    // Немного тёплый оттенок подходит апельсину и монетам.
    vec3 specularColor = vec3(1.0, 0.88, 0.66) * specular * 0.70;

    // Складываем фон, рассеянный свет и блик.
    fragColor = vec4(min(ambientColor + diffuseColor + specularColor, vec3(1.0)), 1.0);      // min(..., vec3(1.0)) ограничивает цвет, чтобы он не стал ярче максимума.

    return;
  }

  // Обычный режим света без общей подсветки.
  vec3 ambientColor = baseColor * 0.22;    // слабый фоновый свет.
  vec3 diffuseColor = baseColor * diffuse * 0.92; // основной рассеянный свет от источника.
  vec3 specularColor = vec3(1.0, 0.86, 0.62) * specular;  // светлый блик.

  // Финальный цвет пикселя.
  fragColor = vec4(ambientColor + diffuseColor + specularColor, 1.0);  // alpha = 1.0, значит объект полностью непрозрачный.
}
`;


/* ---------- 4. Компиляция GLSL-шейдеров и получение locations: шейдерные строки компилируются и связываются в одну WebGL-программу. ---------- */

// Locations — это адреса uniform/attribute-переменных внутри GPU-программы.
// Компилирует один GLSL-шейдер: vertex или fragment.
// Ошибка компиляции обычно означает синтаксическую ошибку внутри shader source.
function compileShader(type, source) {
  const shader = gl.createShader(type);
  // Передаём GLSL-текст внутрь объекта шейдера.
  gl.shaderSource(shader, source);
  // Компилируем GLSL в GPU-исполняемый код.
  gl.compileShader(shader);

  // Проверка: без WebGL2 лабораторная не сможет отрисовать 3D-сцену.
  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    const info = gl.getShaderInfoLog(shader);
    gl.deleteShader(shader);
    throw new Error(`Ошибка компиляции шейдера:\n${info}`);
  }

  // Возвращаем результат функции вызывающему коду.
  return shader;
}

// Собирает vertex shader и fragment shader в одну GPU-программу.
// Только после linkProgram можно получать uniform/attribute locations.
function createProgram(vertexSource, fragmentSource) {
  const vertexShader = compileShader(gl.VERTEX_SHADER, vertexSource);
  const fragmentShader = compileShader(gl.FRAGMENT_SHADER, fragmentSource);
  const shaderProgram = gl.createProgram();

  // Прикрепляем shader к программе.
  gl.attachShader(shaderProgram, vertexShader);
  // Прикрепляем shader к программе.
  gl.attachShader(shaderProgram, fragmentShader);
  // Связываем vertex и fragment shader.
  gl.linkProgram(shaderProgram);

  // Проверка: без WebGL2 лабораторная не сможет отрисовать 3D-сцену.
  if (!gl.getProgramParameter(shaderProgram, gl.LINK_STATUS)) {
    throw new Error(`Ошибка линковки программы:\n${gl.getProgramInfoLog(shaderProgram)}`);
  }

  // Возвращаем результат функции вызывающему коду.
  return shaderProgram;
}

// Компилируем и связываем два шейдера в одну программу.
const program = createProgram(vertexShaderSource, fragmentShaderSource);

// locations хранит адреса всех attribute и uniform в шейдерной программе.
const locations = {
  attributes: {
    position: gl.getAttribLocation(program, 'aPosition'),
    normal: gl.getAttribLocation(program, 'aNormal'),
    texCoord: gl.getAttribLocation(program, 'aTexCoord'),
    tangent: gl.getAttribLocation(program, 'aTangent'),
    bitangent: gl.getAttribLocation(program, 'aBitangent'),
  },
  uniforms: {
    projectionMatrix: gl.getUniformLocation(program, 'uProjectionMatrix'),
    viewMatrix: gl.getUniformLocation(program, 'uViewMatrix'),
    modelMatrix: gl.getUniformLocation(program, 'uModelMatrix'),
    normalMatrix: gl.getUniformLocation(program, 'uNormalMatrix'),
    colorTexture: gl.getUniformLocation(program, 'uColorTexture'),
    heightTexture: gl.getUniformLocation(program, 'uHeightTexture'),
    normalTexture: gl.getUniformLocation(program, 'uNormalTexture'),
    lightPosition: gl.getUniformLocation(program, 'uLightPosition'),
    cameraPosition: gl.getUniformLocation(program, 'uCameraPosition'),
    objectColor: gl.getUniformLocation(program, 'uObjectColor'),
    bumpStrength: gl.getUniformLocation(program, 'uBumpStrength'),
    normalStrength: gl.getUniformLocation(program, 'uNormalStrength'),
    specularStrength: gl.getUniformLocation(program, 'uSpecularStrength'),
    shadowStrength: gl.getUniformLocation(program, 'uShadowStrength'),
    globalLightEnabled: gl.getUniformLocation(program, 'uGlobalLightEnabled'),
    mode: gl.getUniformLocation(program, 'uMode'),
  },
};



/* ---------- 5. Текстуры: цвет, height map апельсина, normal map монет ---------- */

// Создаёт WebGL-текстуру из canvas.
// Используется для процедурных текстур и для PNG, изменённых через canvas.
function createTextureFromCanvas(sourceCanvas, options = {}) {
  const texture = gl.createTexture();

  // WebGL делает эту текстуру активной для последующих операций.
  gl.bindTexture(gl.TEXTURE_2D, texture);
  gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, options.flipY ?? true);  // Настройка ориентации текстуры по вертикали при загрузке.
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, sourceCanvas);  // Передаём пиксели текстуры из CPU/DOM в GPU.
  
  // Настраиваем фильтрацию или повторение текстуры.
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, options.wrapS ?? gl.REPEAT);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, options.wrapT ?? gl.REPEAT);
  
  gl.generateMipmap(gl.TEXTURE_2D);  // Создаём mipmap-уровни для корректного уменьшения текстуры.
  gl.bindTexture(gl.TEXTURE_2D, null);  // WebGL делает эту текстуру активной для последующих операций.

  return texture;
}


// Создаёт WebGL-текстуру из загруженного изображения.
// WebGL получает пиксели через texImage2D.
function createTextureFromImage(image, options = {}) {
  const texture = gl.createTexture();

  gl.bindTexture(gl.TEXTURE_2D, texture);  // WebGL делает эту текстуру активной для последующих операций.
  gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, options.flipY ?? true);  // Настройка ориентации текстуры по вертикали при загрузке.
  gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, image);  // Передаём пиксели текстуры из CPU/DOM в GPU.
  
  // Настраиваем фильтрацию или повторение текстуры.
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, options.wrapS ?? gl.REPEAT);
  gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, options.wrapT ?? gl.REPEAT);
  
  gl.generateMipmap(gl.TEXTURE_2D);  // Создаём mipmap-уровни для корректного уменьшения текстуры.
  gl.bindTexture(gl.TEXTURE_2D, null);  // WebGL делает эту текстуру активной для последующих операций.

  return texture;
}


// Асинхронно загружает PNG/JPG по URL.
// Если файл не найден, вызывается fallbackFactory и создаётся запасная текстура.
async function loadTextureFromUrl(url, fallbackFactory, options = {}) {
  try {
    const image = new Image();
    image.src = url;
    await image.decode();
    // Возвращаем результат функции вызывающему коду.
    return createTextureFromImage(image, options);
  } catch (error) {
    console.warn(`Не удалось загрузить текстуру ${url}. Используется процедурная запасная текстура.`, error);
    // Возвращаем результат функции вызывающему коду.
    return fallbackFactory();
  }
}


// Усиливает выемку на уже загруженных PNG-текстурах апельсина.
// Это нужно, чтобы не перерисовывать ассеты вручную: код берёт orange_height_map.png
// и orange_color_texture.png, а затем добавляет более крупную и тёмную ямку.
// Загружает текстуру апельсина и усиливает выемку прямо через canvas.
// dentMode='height' делает ямку глубже в height map, dentMode='color' затемняет цвет.
async function loadTextureFromUrlWithOrangeDent(url, fallbackFactory, dentMode = 'height', options = {}) {
  try {
    const image = new Image();
    image.src = url;
    await image.decode();

    const c = document.createElement('canvas');
    c.width = image.width;
    c.height = image.height;

    const ctx = c.getContext('2d');
    ctx.drawImage(image, 0, 0);

    // Координаты ямки на UV-текстуре.
    // X больше -> правее, Y больше -> ниже.
    const dentX = c.width * 0.655;
    const dentY = c.height * 0.60;

    // Радиус ямки. Увеличь число, если нужно сделать выемку шире.
    const dentRadius = c.width * 0.078;

    const gradient = ctx.createRadialGradient(
      dentX, dentY, 0,
      dentX, dentY, dentRadius
    );

    // Условие выбирает безопасную ветку выполнения.
    if (dentMode === 'height') {
      // Для height map: чем темнее пиксель, тем ниже/глубже участок поверхности.
      gradient.addColorStop(0.00, 'rgba(0,0,0,1.00)');
      gradient.addColorStop(0.23, 'rgba(0,0,0,0.92)');
      gradient.addColorStop(0.48, 'rgba(24,24,24,0.62)');
      gradient.addColorStop(0.72, 'rgba(70,70,70,0.28)');
      gradient.addColorStop(1.00, 'rgba(142,142,142,0.00)');
    } else {
      // Для цветовой карты: затемняем кожуру там же, где находится углубление.
      gradient.addColorStop(0.00, 'rgba(28,10,0,0.72)');
      gradient.addColorStop(0.30, 'rgba(48,18,0,0.50)');
      gradient.addColorStop(0.60, 'rgba(82,32,0,0.22)');
      gradient.addColorStop(1.00, 'rgba(100,40,0,0.00)');
    }

    ctx.fillStyle = gradient;
    ctx.beginPath();
    ctx.arc(dentX, dentY, dentRadius, 0, Math.PI * 2);
    ctx.fill();

    // Возвращаем результат функции вызывающему коду.
    return createTextureFromCanvas(c, options);
  } catch (error) {
    console.warn(`Не удалось загрузить текстуру ${url}. Используется процедурная запасная текстура.`, error);
    // Возвращаем результат функции вызывающему коду.
    return fallbackFactory();
  }
}


// Создаёт маленькую одноцветную текстуру 2x2.
// Такая текстура используется как безопасная заглушка.
function createSolidColorTexture(color) {
  const c = document.createElement('canvas');
  c.width = 2;
  c.height = 2;

  const ctx = c.getContext('2d');
  ctx.fillStyle = color;
  ctx.fillRect(0, 0, 2, 2);

  // Возвращаем результат функции вызывающему коду.
  return createTextureFromCanvas(c);
}


// Процедурно создаёт grayscale height map апельсиновой кожуры.
// Эта карта используется, если PNG orange_height_map.png не загрузился.
function createOrangeHeightTexture() {
  const size = 512;
  const c = document.createElement('canvas');

  c.width = size;
  c.height = size;

  const ctx = c.getContext('2d');

  ctx.fillStyle = 'rgb(142,142,142)';
  ctx.fillRect(0, 0, size, size);

  // Детерминированный random: картинка не меняется при каждом запуске.
  // let-переменная будет изменяться дальше внутри алгоритма.
  let seed = 74291;
  const rnd = () => {
    seed = (seed * 1664525 + 1013904223) >>> 0;
    // Возвращаем результат функции вызывающему коду.
    return seed / 4294967296;
  };

  // Мелкий шум = основа пористой кожуры.
  const img = ctx.getImageData(0, 0, size, size);
  // Цикл проходит по всем пикселям height map и записывает шум.
  for (let i = 0; i < img.data.length; i += 4) {
    const v = Math.max(0, Math.min(255, 142 + Math.floor((rnd() - 0.5) * 22)));
    img.data[i] = v;
    img.data[i + 1] = v;
    img.data[i + 2] = v;
    img.data[i + 3] = 255;
  }
  ctx.putImageData(img, 0, 0);

  // Тёмные маленькие поры: bump прочитает их как углубления.
  // Цикл добавляет много мелких пор апельсиновой кожуры.
  for (let i = 0; i < 7200; i++) {
    const x = rnd() * size;
    const y = rnd() * size;
    const r = 1.15 + rnd() * 2.25;

    const g = ctx.createRadialGradient(x, y, 0, x, y, r);
    g.addColorStop(0.0, `rgba(78,78,78,${0.26 + rnd() * 0.14})`);
    g.addColorStop(0.45, `rgba(118,118,118,${0.13 + rnd() * 0.10})`);
    g.addColorStop(1.0, `rgba(184,184,184,${0.08 + rnd() * 0.08})`);

    ctx.fillStyle = g;
    ctx.beginPath();
    ctx.arc(x, y, r, 0, Math.PI * 2);
    ctx.fill();
  }

  // Несколько крупных мягких углублений, как на примере из лекции.
  // Цикл добавляет несколько крупных мягких углублений.
  for (let i = 0; i < 22; i++) {
    const x = rnd() * size;
    const y = rnd() * size;
    const r = 4.0 + rnd() * 8.5;

    const g = ctx.createRadialGradient(x, y, 0, x, y, r);
    g.addColorStop(0.0, 'rgba(58,58,58,0.30)');
    g.addColorStop(0.42, 'rgba(95,95,95,0.18)');
    g.addColorStop(0.76, 'rgba(178,178,178,0.10)');
    g.addColorStop(1.0, 'rgba(142,142,142,0.00)');

    ctx.fillStyle = g;
    ctx.beginPath();
    ctx.arc(x, y, r, 0, Math.PI * 2);
    ctx.fill();
  }

  // Лёгкое сглаживание: рельеф становится похож на кожуру, а не на острые камни.
  ctx.globalAlpha = 0.24;
  ctx.filter = 'blur(0.55px)';
  ctx.drawImage(c, 0, 0);
  ctx.filter = 'none';
  ctx.globalAlpha = 1.0;

  // Возвращаем результат функции вызывающему коду.
  return createTextureFromCanvas(c);
}


// Создаёт процедурную цветовую текстуру кирпича.
// В текущей сцене это запасной код, оставленный для fallback.
function createBrickColorTexture() {
  const size = 512;
  const c = document.createElement('canvas');

  c.width = size;
  c.height = size;

  const ctx = c.getContext('2d');

  ctx.fillStyle = '#8a3f24';
  ctx.fillRect(0, 0, size, size);

  const rows = 9;
  const mortar = 8;
  const rowHeight = size / rows;

  // Цикл проходит по строкам процедурной текстуры/сетки.
  for (let row = 0; row < rows; row++) {
    const y0 = row * rowHeight;
    const brickWidth = row % 2 === 0 ? 128 : 154;
    const offset = row % 2 === 0 ? 0 : -brickWidth * 0.5;

    // Цикл повторяет однотипную операцию для набора элементов.
    for (let x0 = offset; x0 < size; x0 += brickWidth) {
      const r = 105 + Math.floor(Math.random() * 38);
      ctx.fillStyle = `rgb(${r},${48 + Math.floor(Math.random() * 22)},${28 + Math.floor(Math.random() * 16)})`;
      ctx.fillRect(x0 + mortar, y0 + mortar, brickWidth - mortar * 2, rowHeight - mortar * 2);
    }
  }

  ctx.fillStyle = 'rgba(220,205,180,0.82)';

  // Цикл проходит по строкам процедурной текстуры/сетки.
  for (let row = 0; row <= rows; row++) {
    ctx.fillRect(0, row * rowHeight - mortar * 0.45, size, mortar);
  }

  // Цикл проходит по строкам процедурной текстуры/сетки.
  for (let row = 0; row < rows; row++) {
    const brickWidth = row % 2 === 0 ? 128 : 154;
    const offset = row % 2 === 0 ? 0 : -brickWidth * 0.5;

    // Цикл повторяет однотипную операцию для набора элементов.
    for (let x = offset; x < size; x += brickWidth) {
      ctx.fillRect(x - mortar * 0.45, row * rowHeight, mortar, rowHeight);
    }
  }

  // Возвращаем результат функции вызывающему коду.
  return createTextureFromCanvas(c);
}



// Создаёт числовую карту высот для кирпичной normal map.
// Значения h затем переводятся в RGB-нормали.
function createBrickHeightData(size) {
  const rows = 9;
  const rowHeight = size / rows;
  const data = new Float32Array(size * size);

  // Двойной цикл проходит по пикселям текстуры.
  for (let y = 0; y < size; y++) {
    // Внутренний цикл обрабатывает текущую колонку пикселей.
    for (let x = 0; x < size; x++) {
      const row = Math.floor(y / rowHeight);
      const brickWidth = row % 2 === 0 ? 128 : 154;
      const offset = row % 2 === 0 ? 0 : brickWidth * 0.5;

      const localX = (x + offset) % brickWidth;
      const localY = y - row * rowHeight;

      const distToMortar = Math.min(
        Math.min(localX, brickWidth - localX),
        Math.min(localY, rowHeight - localY)
      );

      // let-переменная будет изменяться дальше внутри алгоритма.
      let h = 0.34; // раствор ниже

      // Условие выбирает безопасную ветку выполнения.
      if (distToMortar > 7.5) {
        const bevel = Math.min((distToMortar - 7.5) / 14.0, 1.0);
        h = 0.64 + bevel * 0.18 + Math.sin(x * 0.12) * 0.018 + Math.cos(y * 0.16) * 0.018;
      }

      data[y * size + x] = Math.max(0, Math.min(1, h));
    }
  }

  // Возвращаем результат функции вызывающему коду.
  return data;
}

// Генерирует normal map из height data.
// Это fallback для монет, если coin_normal_map.png не найден.
function createBrickNormalTexture() {
  const size = 512;
  const c = document.createElement('canvas');

  c.width = size;
  c.height = size;

  const ctx = c.getContext('2d');
  const img = ctx.createImageData(size, size);
  const h = createBrickHeightData(size);

  // Normal map создаётся из height data: разница высот превращается в RGB-нормаль.
  // Двойной цикл проходит по пикселям текстуры.
  for (let y = 0; y < size; y++) {
    // Внутренний цикл обрабатывает текущую колонку пикселей.
    for (let x = 0; x < size; x++) {
      const xl = Math.max(0, x - 1);
      const xr = Math.min(size - 1, x + 1);
      const yd = Math.max(0, y - 1);
      const yu = Math.min(size - 1, y + 1);

      // let-переменная будет изменяться дальше внутри алгоритма.
      let nx = (h[y * size + xl] - h[y * size + xr]) * 5.0;
      // let-переменная будет изменяться дальше внутри алгоритма.
      let ny = (h[yd * size + x] - h[yu * size + x]) * 5.0;
      // let-переменная будет изменяться дальше внутри алгоритма.
      let nz = 1.0;

      const len = Math.hypot(nx, ny, nz);
      nx /= len;
      ny /= len;
      nz /= len;

      const i = (y * size + x) * 4;
      img.data[i] = Math.floor((nx * 0.5 + 0.5) * 255);
      img.data[i + 1] = Math.floor((ny * 0.5 + 0.5) * 255);
      img.data[i + 2] = Math.floor((nz * 0.5 + 0.5) * 255);
      img.data[i + 3] = 255;
    }
  }

  ctx.putImageData(img, 0, 0);

  // Возвращаем результат функции вызывающему коду.
  return createTextureFromCanvas(c);
}



// textures — общий склад WebGL-текстур сцены.
const textures = {
  white: createSolidColorTexture('#ffffff'),
  orangeColor: createSolidColorTexture('#ef7908'),
  orangeHeight: createOrangeHeightTexture(),
  coinColor: createSolidColorTexture('#d99a2b'),
  coinNormal: createBrickNormalTexture(),
  ground: createSolidColorTexture('#243142'),
};



// Флаг защищает от повторной загрузки текстур.
let texturesReady = false;


// Загружает все текстуры проекта один раз перед созданием сцены.
// texturesReady защищает от повторной загрузки при повторном вызове.
async function setupProjectTextures() {
  // Проверка: если текстуры уже загружены, повторно их не грузим.
  if (texturesReady) return;

  textures.orangeColor = await loadTextureFromUrlWithOrangeDent(
    './assets/orange_color_texture.png',
    () => createSolidColorTexture('#ef7908'),
    'color'
  );

  textures.orangeHeight = await loadTextureFromUrlWithOrangeDent(
    './assets/orange_height_map.png',
    createOrangeHeightTexture,
    'height'
  );

  textures.coinColor = await loadTextureFromUrl(
    './assets/coin_color_texture.png',
    () => createSolidColorTexture('#d99a2b')
  );

  textures.coinNormal = await loadTextureFromUrl(
    './assets/coin_normal_map.png',
    createBrickNormalTexture
  );

  texturesReady = true;
}



/* ---------- 6. Загрузка и разбор OBJ ---------- */

// OBJ-файл переводится из текстового формата в массивы вершин.
// На выходе нужны positions, texcoords, normals и indices.
// Загружает текстовый файл, например OBJ.
// fetch работает при запуске через локальный сервер, а не напрямую file://.
async function loadTextFile(path) {
  const response = await fetch(path);

  // Проверка: если файл не найден или сервер вернул ошибку, останавливаем загрузку.
  if (!response.ok) {
    throw new Error(`Не удалось загрузить ${path}: ${response.status}`);
  }

  // Возвращаем результат функции вызывающему коду.
  return response.text();
}

// Разбирает OBJ-модель в массивы, понятные WebGL.
// OBJ хранит v/vt/vn/f, а WebGL требует плоские массивы чисел.
function parseOBJ(text, modelName) {
  const tempPositions = [];
  const tempTexcoords = [];
  const tempNormals = [];

  const positions = [];
  const texcoords = [];
  const normals = [];
  const indices = [];

  function parseIndex(token, arrayLength) {
    // Условие выбирает безопасную ветку выполнения.
    if (!token) return undefined;

    const index = parseInt(token, 10);

    // Условие выбирает безопасную ветку выполнения.
    if (Number.isNaN(index)) return undefined;

    // Возвращаем результат функции вызывающему коду.
    return index < 0 ? arrayLength + index : index - 1;
  }

  // Если в OBJ нет vt, для шара делаем сферические UV.
  function generateUVFromPosition(p) {
    const len = Math.hypot(p[0], p[1], p[2]) || 1.0;
    const nx = p[0] / len;
    const ny = p[1] / len;
    const nz = p[2] / len;

    // Возвращаем результат функции вызывающему коду.
    return [
      0.5 + Math.atan2(nz, nx) / (Math.PI * 2.0),
      0.5 - Math.asin(ny) / Math.PI,
    ];
  }

  function computeFaceNormal(a, b, c) {
    const ab = vec3.fromValues(b[0] - a[0], b[1] - a[1], b[2] - a[2]);
    const ac = vec3.fromValues(c[0] - a[0], c[1] - a[1], c[2] - a[2]);
    const n = vec3.create();

    vec3.cross(n, ab, ac);
    vec3.normalize(n, n);

    // Возвращаем результат функции вызывающему коду.
    return [n[0], n[1], n[2]];
  }

  function pushVertex(token, faceNormal) {
    const comps = token.split('/');

    const pIndex = parseIndex(comps[0], tempPositions.length);
    const tIndex = parseIndex(comps[1], tempTexcoords.length);
    const nIndex = parseIndex(comps[2], tempNormals.length);

    const p = tempPositions[pIndex];

    // Условие выбирает безопасную ветку выполнения.
    if (!p) return;

    const uv = tempTexcoords[tIndex] ?? generateUVFromPosition(p);
    const n = tempNormals[nIndex] ?? faceNormal;

    positions.push(p[0], p[1], p[2]);
    texcoords.push(uv[0], uv[1]);
    normals.push(n[0], n[1], n[2]);
    indices.push(indices.length);
  }

  // Цикл читает OBJ построчно.
  for (const rawLine of text.split(/\r?\n/)) {
    const line = rawLine.trim();

    // Условие выбирает безопасную ветку выполнения.
    if (line === '' || line.startsWith('#')) continue;

    const parts = line.split(/\s+/);

    // Ветка OBJ: строка v задаёт координату вершины.
    if (parts[0] === 'v') {
      tempPositions.push([parseFloat(parts[1]), parseFloat(parts[2]), parseFloat(parts[3])]);
    } else if (parts[0] === 'vt') {
      tempTexcoords.push([parseFloat(parts[1]), parseFloat(parts[2])]);
    } else if (parts[0] === 'vn') {
      tempNormals.push([parseFloat(parts[1]), parseFloat(parts[2]), parseFloat(parts[3])]);
    } else if (parts[0] === 'f') {
      const tokens = parts.slice(1);

      // Проверка: грань меньше треугольника нельзя рисовать.
      if (tokens.length < 3) continue;

      const p0 = tempPositions[parseIndex(tokens[0].split('/')[0], tempPositions.length)];
      const p1 = tempPositions[parseIndex(tokens[1].split('/')[0], tempPositions.length)];
      const p2 = tempPositions[parseIndex(tokens[2].split('/')[0], tempPositions.length)];

      // Условие выбирает безопасную ветку выполнения.
      if (!p0 || !p1 || !p2) continue;

      const faceNormal = computeFaceNormal(p0, p1, p2);

      // Цикл повторяет однотипную операцию для набора элементов.
      for (let i = 1; i < tokens.length - 1; i++) {
        pushVertex(tokens[0], faceNormal);
        pushVertex(tokens[i], faceNormal);
        pushVertex(tokens[i + 1], faceNormal);
      }
    }
  }

  // Проверка: пустая модель считается ошибкой.
  if (positions.length === 0) {
    throw new Error(`${modelName}: вершины не найдены.`);
  }

  console.log(`${modelName}: вершин после триангуляции =`, positions.length / 3);

  // Возвращаем результат функции вызывающему коду.
  return { positions, texcoords, normals, indices };
}


/* ---------- 7. Запасная геометрия: используется, если OBJ не загрузился ---------- */

// запасные модели нужны, чтобы сцена не ломалась при ошибке загрузки assets.
// Если OBJ не найден, апельсин станет процедурной сферой, а монеты — процедурной стопкой.
// Создаёт процедурную UV-сферу.
// Используется как запасная модель апельсина.
function createSphereGeometry(latitudeBands = 48, longitudeBands = 64) {
  const positions = [];
  const texcoords = [];
  const normals = [];
  const indices = [];

  // Цикл по широтам строит вершины сферы.
  for (let lat = 0; lat <= latitudeBands; lat++) {
    const theta = lat * Math.PI / latitudeBands;
    const sinTheta = Math.sin(theta);
    const cosTheta = Math.cos(theta);

    // Вложенный цикл по долготам строит кольцо вершин сферы.
    for (let lon = 0; lon <= longitudeBands; lon++) {
      const phi = lon * 2.0 * Math.PI / longitudeBands;

      const x = Math.cos(phi) * sinTheta;
      const y = cosTheta;
      const z = Math.sin(phi) * sinTheta;

      positions.push(x, y, z);
      normals.push(x, y, z);
      texcoords.push(lon / longitudeBands, lat / latitudeBands);
    }
  }

  // Цикл по широтам строит вершины сферы.
  for (let lat = 0; lat < latitudeBands; lat++) {
    // Вложенный цикл по долготам строит кольцо вершин сферы.
    for (let lon = 0; lon < longitudeBands; lon++) {
      const first = lat * (longitudeBands + 1) + lon;
      const second = first + longitudeBands + 1;

      indices.push(first, second, first + 1);
      indices.push(second, second + 1, first + 1);
    }
  }

  // Возвращаем результат функции вызывающему коду.
  return { positions, texcoords, normals, indices };
}

// Создаёт квадратную плоскость из двух треугольников.
// Используется для пола и мягких контактных теней.
function createPlaneGeometry(size = 1) {
  const h = size / 2;

  // Возвращаем результат функции вызывающему коду.
  return {
    positions: [
      -h, 0, -h,
      h, 0, -h,
      h, 0, h,
      -h, 0, h,
    ],
    texcoords: [0, 0, 1, 0, 1, 1, 0, 1],
    normals: [0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1, 0],
    indices: [0, 1, 2, 0, 2, 3],
  };
}

// Создаёт коробку из 6 граней.
// В сцене может использоваться как запасная тестовая геометрия.
function createBoxGeometry(width = 2, height = 2, depth = 0.3) {
  const w = width / 2;
  const h = height / 2;
  const d = depth / 2;

  const positions = [];
  const texcoords = [];
  const normals = [];
  const indices = [];

  function addFace(corners, normal) {
    const start = positions.length / 3;

    // Цикл повторяет однотипную операцию для набора элементов.
    for (const c of corners) {
      positions.push(c[0], c[1], c[2]);
      normals.push(normal[0], normal[1], normal[2]);
    }

    texcoords.push(0, 0, 1, 0, 1, 1, 0, 1);
    indices.push(start, start + 1, start + 2, start, start + 2, start + 3);
  }

  addFace([[-w, -h, d], [w, -h, d], [w, h, d], [-w, h, d]], [0, 0, 1]);
  addFace([[w, -h, -d], [-w, -h, -d], [-w, h, -d], [w, h, -d]], [0, 0, -1]);
  addFace([[-w, h, d], [w, h, d], [w, h, -d], [-w, h, -d]], [0, 1, 0]);
  addFace([[-w, -h, -d], [w, -h, -d], [w, -h, d], [-w, -h, d]], [0, -1, 0]);
  addFace([[w, -h, d], [w, -h, -d], [w, h, -d], [w, h, d]], [1, 0, 0]);
  addFace([[-w, -h, -d], [-w, -h, d], [-w, h, d], [-w, h, -d]], [-1, 0, 0]);

  // Возвращаем результат функции вызывающему коду.
  return { positions, texcoords, normals, indices };
}

// Создаёт процедурную стопку монет из цилиндров.
// Используется, если OBJ coin_stack.obj не загрузился.
function createCoinStackGeometry(coins = 6, segments = 96) {
  const positions = [];
  const texcoords = [];
  const normals = [];
  const indices = [];
  const radius = 1.0;
  const thickness = 0.13;
  const gap = 0.012;
  const startY = -((coins * (thickness + gap) - gap) / 2.0);

  function pushVertex(position, uv, normal) {
    const index = positions.length / 3;
    positions.push(position[0], position[1], position[2]);
    texcoords.push(uv[0], uv[1]);
    normals.push(normal[0], normal[1], normal[2]);
    // Возвращаем результат функции вызывающему коду.
    return index;
  }

  // Цикл создаёт каждую монету в стопке.
  for (let coin = 0; coin < coins; coin++) {
    const y0 = startY + coin * (thickness + gap);
    const y1 = y0 + thickness;
    const offsetX = 0.025 * Math.sin(coin * 1.7);
    const offsetZ = 0.018 * Math.cos(coin * 1.2);
    const topCenter = pushVertex([offsetX, y1, offsetZ], [0.5, 0.5], [0, 1, 0]);
    const bottomCenter = pushVertex([offsetX, y0, offsetZ], [0.5, 0.5], [0, -1, 0]);
    const top = [];
    const bottom = [];
    const sideTop = [];
    const sideBottom = [];

    // Цикл повторяет однотипную операцию для набора элементов.
    for (let i = 0; i < segments; i++) {
      const angle = Math.PI * 2.0 * i / segments;
      const x = offsetX + radius * Math.cos(angle);
      const z = offsetZ + radius * Math.sin(angle);
      const normal = [Math.cos(angle), 0, Math.sin(angle)];
      const diskUv = [0.5 + 0.5 * Math.cos(angle), 0.5 + 0.5 * Math.sin(angle)];

      top.push(pushVertex([x, y1, z], diskUv, [0, 1, 0]));
      bottom.push(pushVertex([x, y0, z], diskUv, [0, -1, 0]));
      sideTop.push(pushVertex([x, y1, z], [i / segments, 1], normal));
      sideBottom.push(pushVertex([x, y0, z], [i / segments, 0], normal));
    }

    // Цикл повторяет однотипную операцию для набора элементов.
    for (let i = 0; i < segments; i++) {
      const next = (i + 1) % segments;
      indices.push(topCenter, top[i], top[next]);
      indices.push(bottomCenter, bottom[next], bottom[i]);
      indices.push(sideBottom[i], sideTop[i], sideTop[next]);
      indices.push(sideBottom[i], sideTop[next], sideBottom[next]);
    }
  }

  // Возвращаем результат функции вызывающему коду.
  return { positions, texcoords, normals, indices };
}


/* ---------- 8. Подготовка геометрии: нормализация размера + tangent/bitangent ---------- */

// геометрия приводится к нужному размеру и получает TBN-базис.
// TBN обязателен для bump/normal mapping, потому что текстуры живут в UV-пространстве.

// Центрирует модель и приводит её к нужному размеру.
// Это нужно, потому что разные OBJ могут иметь разные масштабы.
function normalizeGeometryScale(geometry, targetSize = 2.0) {
  const p = geometry.positions;  // плоский массив координат: [x, y, z, x, y, z, ...].

  // Минимальные координаты нужны, чтобы найти левую/нижнюю/дальнюю границу модели.
  let minX = Infinity;
  let minY = Infinity;
  let minZ = Infinity;

  // Максимальные координаты нужны, чтобы найти правую/верхнюю/ближнюю границу модели.
  let maxX = -Infinity;
  let maxY = -Infinity;
  let maxZ = -Infinity;

  // Проходим по всем вершинам.
  // Шаг i += 3, потому что одна вершина хранится как три числа: x, y, z.
  for (let i = 0; i < p.length; i += 3) {
    // Обновляем минимальные координаты модели.
    minX = Math.min(minX, p[i]);
    minY = Math.min(minY, p[i + 1]);
    minZ = Math.min(minZ, p[i + 2]);

    // Обновляем максимальные координаты модели.
    maxX = Math.max(maxX, p[i]);
    maxY = Math.max(maxY, p[i + 1]);
    maxZ = Math.max(maxZ, p[i + 2]);
  }

  const cx = (minX + maxX) / 2;  // Центр модели по X.
  const cy = (minY + maxY) / 2;  // Центр модели по Y.
  const cz = (minZ + maxZ) / 2;  // Центр модели по Z.

  // Находим коэффициент масштаба.
  // Берём самую большую сторону модели, чтобы объект целиком поместился в targetSize.
  // 0.00001 защищает от деления на ноль.
  const scale = targetSize / Math.max(maxX - minX, maxY - minY, maxZ - minZ, 0.00001);

  // Сюда запишем новые координаты после центрирования и масштабирования.
  const normalized = [];

  // Снова проходим по всем вершинам.
  for (let i = 0; i < p.length; i += 3) {
    normalized.push(
      // Сначала вычитаем центр, чтобы модель оказалась вокруг (0,0,0),
      // потом умножаем на scale, чтобы привести к нужному размеру.
      (p[i] - cx) * scale,
      (p[i + 1] - cy) * scale,
      (p[i + 2] - cz) * scale
    );
  }

  return { ...geometry, positions: normalized };
}


// Вычисляет tangent и bitangent для каждой вершины.
// Tangent показывает направление оси U текстуры на поверхности.
// Bitangent показывает направление оси V текстуры на поверхности.
// Normal показывает направление наружу от поверхности.
// Вместе они образуют TBN-базис, нужный для normal mapping.
function computeTangentsAndBitangents(geometry) {
  const { positions, texcoords, normals, indices } = geometry;  // Достаём основные массивы геометрии.

  // tangents — массив касательных векторов для всех вершин.
  // Размер такой же, как у positions: по 3 числа на вершину.
  const tangents = new Array(positions.length).fill(0);

  // bitangents — массив бикасательных векторов для всех вершин.
  const bitangents = new Array(positions.length).fill(0);

  // Добавляет вектор v к вершине vertexIndex.
  // Это нужно, потому что одна вершина может входить в несколько треугольников,
  // и её tangent/bitangent накапливается из соседних граней.
  function addVec3(array, vertexIndex, v) {
    array[vertexIndex * 3] += v[0];
    array[vertexIndex * 3 + 1] += v[1];
    array[vertexIndex * 3 + 2] += v[2];
  }

  // Проходим по всем треугольникам.
  // В indices каждые 3 числа — это один треугольник.
  for (let i = 0; i < indices.length; i += 3) {
    // Индексы трёх вершин текущего треугольника.
    const i0 = indices[i];
    const i1 = indices[i + 1];
    const i2 = indices[i + 2];

    // Координаты трёх вершин треугольника в 3D.
    const p0 = vec3.fromValues(positions[i0 * 3], positions[i0 * 3 + 1], positions[i0 * 3 + 2]);
    const p1 = vec3.fromValues(positions[i1 * 3], positions[i1 * 3 + 1], positions[i1 * 3 + 2]);
    const p2 = vec3.fromValues(positions[i2 * 3], positions[i2 * 3 + 1], positions[i2 * 3 + 2]);

    // UV-координаты этих же вершин на текстуре.
    const uv0 = [texcoords[i0 * 2], texcoords[i0 * 2 + 1]];
    const uv1 = [texcoords[i1 * 2], texcoords[i1 * 2 + 1]];
    const uv2 = [texcoords[i2 * 2], texcoords[i2 * 2 + 1]];

    // edge1 и edge2 — стороны треугольника в 3D.
    const edge1 = vec3.create();
    const edge2 = vec3.create();

    vec3.subtract(edge1, p1, p0);  // edge1 = p1 - p0.
    vec3.subtract(edge2, p2, p0);  // edge2 = p2 - p0.
 
    // duv1 и duv2 — такие же стороны, но в UV-пространстве текстуры.
    const duv1 = [uv1[0] - uv0[0], uv1[1] - uv0[1]];
    const duv2 = [uv2[0] - uv0[0], uv2[1] - uv0[1]];

    // den — определитель UV-преобразования.
    // Он показывает, можно ли корректно связать 3D-треугольник с UV-треугольником.
    const den = duv1[0] * duv2[1] - duv2[0] * duv1[1];

    // Запасное направление tangent.
    // Используется, если UV плохие или den почти равен нулю.
    let tangent = vec3.fromValues(1, 0, 0);

    // Запасное направление bitangent.
    let bitangent = vec3.fromValues(0, 1, 0);

    // Если den не нулевой, можно вычислить настоящий tangent/bitangent.
    if (Math.abs(den) > 0.000001) {
      const f = 1.0 / den;

      tangent = vec3.fromValues(
        f * (duv2[1] * edge1[0] - duv1[1] * edge2[0]),
        f * (duv2[1] * edge1[1] - duv1[1] * edge2[1]),
        f * (duv2[1] * edge1[2] - duv1[1] * edge2[2])
      );

      bitangent = vec3.fromValues(
        f * (-duv2[0] * edge1[0] + duv1[0] * edge2[0]),
        f * (-duv2[0] * edge1[1] + duv1[0] * edge2[1]),
        f * (-duv2[0] * edge1[2] + duv1[0] * edge2[2])
      );

      vec3.normalize(tangent, tangent);
      vec3.normalize(bitangent, bitangent);
    }

    addVec3(tangents, i0, tangent);
    addVec3(tangents, i1, tangent);
    addVec3(tangents, i2, tangent);

    addVec3(bitangents, i0, bitangent);
    addVec3(bitangents, i1, bitangent);
    addVec3(bitangents, i2, bitangent);
  }

  
  // После накопления нужно привести TBN к аккуратному виду:
  // tangent должен быть перпендикулярен normal,
  // bitangent восстанавливаем через cross(normal, tangent).
  for (let i = 0; i < positions.length / 3; i++) {
    // Нормаль текущей вершины.
    const n = vec3.fromValues(normals[i * 3], normals[i * 3 + 1], normals[i * 3 + 2]);

    // Накопленный tangent текущей вершины.
    let t = vec3.fromValues(tangents[i * 3], tangents[i * 3 + 1], tangents[i * 3 + 2]);
    
    // Накопленный bitangent текущей вершины.
    let b = vec3.fromValues(bitangents[i * 3], bitangents[i * 3 + 1], bitangents[i * 3 + 2]);

    // Если tangent получился слишком маленький, ставим безопасное направление.
    if (vec3.length(t) < 0.0001) t = vec3.fromValues(1, 0, 0);

    vec3.normalize(t, t);  // Делаем tangent единичной длины.

    const projected = vec3.create();
    vec3.scale(projected, n, vec3.dot(n, t));
    vec3.subtract(t, t, projected);
    vec3.normalize(t, t);

    vec3.cross(b, n, t);
    vec3.normalize(b, b);

    tangents[i * 3] = t[0];
    tangents[i * 3 + 1] = t[1];
    tangents[i * 3 + 2] = t[2];

    bitangents[i * 3] = b[0];
    bitangents[i * 3 + 1] = b[1];
    bitangents[i * 3 + 2] = b[2];
  }

  return { ...geometry, tangents, bitangents };
}


/* ---------- 9. Создание GPU mesh: VAO + буферы вершин + index buffer ---------- */

// CPU-массивы превращаются в GPU-буферы.
// VAO запоминает, какой буфер соответствует какому атрибуту шейдера.

// Создаёт GPU-mesh: VAO + несколько VBO + index buffer.
// После этого объект можно быстро рисовать через drawElements.
function createMesh(geometry) {
  const g = computeTangentsAndBitangents(geometry);

  const vao = gl.createVertexArray();
  // Привязываем VAO: WebGL узнаёт, какие буферы читать.
  gl.bindVertexArray(vao);

  function attr(location, data, size) {
    const buffer = gl.createBuffer();

    gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(data), gl.STATIC_DRAW);
    gl.vertexAttribPointer(location, size, gl.FLOAT, false, 0, 0);
    // Включаем WebGL-состояние для текущего прохода.
    gl.enableVertexAttribArray(location);
  }

  attr(locations.attributes.position, g.positions, 3);
  attr(locations.attributes.normal, g.normals, 3);
  attr(locations.attributes.texCoord, g.texcoords, 2);
  attr(locations.attributes.tangent, g.tangents, 3);
  attr(locations.attributes.bitangent, g.bitangents, 3);

  const IndexArrayType = g.positions.length / 3 > 65535 ? Uint32Array : Uint16Array;
  const indexType = IndexArrayType === Uint32Array ? gl.UNSIGNED_INT : gl.UNSIGNED_SHORT;

  const indexBuffer = gl.createBuffer();

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, indexBuffer);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new IndexArrayType(g.indices), gl.STATIC_DRAW);
  // Привязываем VAO: WebGL узнаёт, какие буферы читать.
  gl.bindVertexArray(null);

  // Возвращаем результат функции вызывающему коду.
  return { vao, indexCount: g.indices.length, indexType };
}


/* ---------- 10. Камера, свет и сцена ---------- */

// описываем камеру, источник света и список объектов сцены.
// Сцена — это обычные JS-объекты с mesh, position, rotation, texture и mode.
// Камера описывает точку наблюдения и направление взгляда.
const camera = {
  position: [0.0, 0.45, 7.8],
  target: [0.0, 0.0, 0.0],
};

// Выбирает активный источник света.
// Общий свет берёт фиксированную позицию, ручной — значения Light X/Y/Z.
function getLightPosition() {
  // Условие выбирает безопасную ветку выполнения.
  if (isGlobalLightEnabled()) {
    // Возвращаем результат функции вызывающему коду.
    return getGlobalLightPosition();
  }

  // Возвращаем результат функции вызывающему коду.
  return [
    sliderValue(ui.lightX, -2.4),
    sliderValue(ui.lightY, 4.4),
    sliderValue(ui.lightZ, 5.0),
  ];
}

// Создаёт матрицу вида камеры.
// lookAt задаёт, откуда камера смотрит и куда направлена.
function createViewMatrix() {
  const view = mat4.create();

  mat4.lookAt(view, camera.position, camera.target, [0, 1, 0]);

  // Возвращаем результат функции вызывающему коду.
  return view;
}

// Сюда попадут основные объекты: пол, апельсин, монеты.
let sceneObjects = [];
// Сюда попадут отдельные плоскости мягких теней.
let shadowObjects = [];

// Главная сборка сцены: текстуры, модели, mesh-объекты, список объектов.
// Вызывается один раз перед первым кадром.
async function buildScene() {
  await setupProjectTextures();

  let orangeGeometry;
  let coinGeometry;

  try {
    orangeGeometry = parseOBJ(await loadTextFile('./assets/orange.obj'), 'assets/orange.obj');
  } catch (error) {
    console.warn(error);
    orangeGeometry = createSphereGeometry(56, 72);
  }

  try {
    coinGeometry = parseOBJ(await loadTextFile('./assets/coin_stack.obj'), 'assets/coin_stack.obj');
  } catch (error) {
    console.warn(error);
    coinGeometry = createCoinStackGeometry();
  }

  orangeGeometry = normalizeGeometryScale(orangeGeometry, 2.28);
  coinGeometry = normalizeGeometryScale(coinGeometry, 2.05);

  const orangeMesh = createMesh(orangeGeometry);
  const coinMesh = createMesh(coinGeometry);
  const groundMesh = createMesh(createPlaneGeometry(9.0));
  const shadowMesh = createMesh(createPlaneGeometry(2.6));

  sceneObjects = [
    {
      name: 'Плоскость',
      mesh: groundMesh,
      position: [0.0, -1.34, 0.0],
      rotation: [0, 0, 0],
      scale: [1, 1, 0.72],
      colorTexture: textures.ground,
      heightTexture: textures.white,
      normalTexture: textures.white,
      objectColor: [1, 1, 1],
      mode: 0,
      rotates: false,
    },
    {
      name: 'Апельсин: bump mapping',
      mesh: orangeMesh,
      position: [-2.05, 0.0, 0.0],
      rotation: [0, -0.55, 0],
      scale: [1, 1, 1],
      colorTexture: textures.orangeColor,
      heightTexture: textures.orangeHeight,
      normalTexture: textures.white,
      objectColor: [1.0, 0.72, 0.42],
      mode: 1,
      rotates: true,
    },
    {
      name: 'Монеты: normal mapping',
      mesh: coinMesh,
      position: [2.05, -0.20, 0.0],
      rotation: [0.18, -0.42, Math.PI * 0.5],
      scale: [1, 1, 1],
      colorTexture: textures.coinColor,
      heightTexture: textures.white,
      normalTexture: textures.coinNormal,
      objectColor: [1, 1, 1],
      mode: 2,
      rotates: true,
    },
  ];

    shadowObjects = [
    {
      name: 'Тень апельсина',
      followTarget: 'Апельсин: bump mapping',
      mesh: shadowMesh,
      // Тень больше не стоит в фиксированной точке.
      // Она каждый кадр пересчитывается от позиции источника света и позиции апельсина.
      groundY: -1.318,
      anchorYOffset: 0.35,
      baseScale: [0.92, 1, 0.68],
      maxDistanceFromObject: 0.85,
      rotation: [0, 0, 0],
      scale: [1.06, 1, 0.46],
      colorTexture: textures.white,
      heightTexture: textures.white,
      normalTexture: textures.white,
      objectColor: [1, 1, 1],
      mode: 3,
      rotates: false,
    },
    {
      name: 'Тень монет',
      followTarget: 'Монеты: normal mapping',
      mesh: shadowMesh,
      // Для монет тень тоже зависит от света, поэтому при перемещении Light X/Y/Z
      // овал уходит в правильную сторону и вытягивается сильнее при низком свете.
      groundY: -1.316,
      anchorYOffset: 0.18,
      baseScale: [1.22, 1, 0.52],
      maxDistanceFromObject: 0.75,
      rotation: [0, 0, 0],
      scale: [1.00, 1, 0.40],
      colorTexture: textures.white,
      heightTexture: textures.white,
      normalTexture: textures.white,
      objectColor: [1, 1, 1],
      mode: 3,
      rotates: false,
    },
  ];
}


/* ---------- 11. Матрицы модели и отрисовка ---------- */

// каждый объект получает model matrix и отправляется на отрисовку.
// Здесь связываются CPU-данные сцены и uniform-переменные GPU.

// Возвращает поворот объекта вокруг оси Y.
function getObjectRotationY(object) {
  return object.rotation[1];
}

// Время предыдущего кадра нужно для плавной анимации по delta time.
let previousFrameSeconds = null;

// Обновляет вращение объектов между кадрами.
// Если autoRotate выключен, углы не меняются и объекты остаются на месте.
function updateSceneAnimation(timeSeconds) {
  const deltaSeconds = previousFrameSeconds === null ? 0 : Math.min(timeSeconds - previousFrameSeconds, 0.05);
  previousFrameSeconds = timeSeconds;

  const autoRotationEnabled = ui.autoRotate?.checked === true;
  // Проверка: если вращение выключено, углы остаются прежними.
  if (!autoRotationEnabled) return;

  const speed = sliderValue(ui.rotationSpeed, 0.28);

  // Цикл обновляет только объекты, у которых включён флаг rotates.
  for (const object of sceneObjects) {
    // Проверка: вращаем только помеченные объекты.
    if (object.rotates) {
      object.rotation[1] += deltaSeconds * speed;
    }
  }
}

// Ищет объект сцены по имени.
// Это нужно теням: они следуют за целевым объектом через followTarget.
function findSceneObjectByName(name) {
  return sceneObjects.find((object) => object.name === name);
}

// Ограничивает число диапазоном [min; max].
// Используется, чтобы тени не улетали слишком далеко.
function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value));
}

// Считает положение, поворот и масштаб мягкой тени.
// Тень проецируется на плоскость пола по направлению от света к объекту.
function getProjectedShadowTransform(shadow, fixedLightPosition) {
  const target = findSceneObjectByName(shadow.followTarget);

  // Условие выбирает безопасную ветку выполнения.
  if (!target) {
    return {
      position: shadow.position ?? [0, shadow.groundY ?? -1.318, 0],
      rotationY: shadow.rotation[1],
      scale: shadow.scale,
    };
  }

  const groundY = shadow.groundY ?? -1.318;
  const anchorY = target.position[1] + (shadow.anchorYOffset ?? 0.0);
  const anchor = [target.position[0], anchorY, target.position[2]];

  const lightToAnchor = [
    anchor[0] - fixedLightPosition[0],
    anchor[1] - fixedLightPosition[1],
    anchor[2] - fixedLightPosition[2],
  ];

  // Пересечение луча "свет -> объект" с плоскостью пола.
  // Это даёт направление падения тени: если двигаем Light X/Y/Z, тень сразу уходит в другую сторону.
  let t = 1.0;
  if (Math.abs(lightToAnchor[1]) > 0.0001) {
    t = (groundY - fixedLightPosition[1]) / lightToAnchor[1];
  }
  t = clamp(t, 0.0, 4.0);

  let projectedX = fixedLightPosition[0] + lightToAnchor[0] * t;
  let projectedZ = fixedLightPosition[2] + lightToAnchor[2] * t;

  // Ограничиваем слишком длинный сдвиг, чтобы тень не улетала за сцену при низком свете.
  let offsetX = projectedX - target.position[0];
  let offsetZ = projectedZ - target.position[2];
  const offsetLength = Math.hypot(offsetX, offsetZ);
  const maxDistance = shadow.maxDistanceFromObject ?? 1.4;

  if (offsetLength > maxDistance) {
    const k = maxDistance / offsetLength;
    offsetX *= k;
    offsetZ *= k;
    projectedX = target.position[0] + offsetX;
    projectedZ = target.position[2] + offsetZ;
  }

  // Овал тени вытягивается по направлению падения света.
  // Чем больше горизонтальный сдвиг от объекта, тем длиннее тень.
  const baseScale = shadow.baseScale ?? shadow.scale;
  const lengthFactor = clamp(1.0 + offsetLength * 0.24, 1.0, 1.35);
  const widthFactor = clamp(1.0 - offsetLength * 0.04, 0.90, 1.0);

  // Локальная длинная ось плоскости — X, поэтому поворачиваем её в сторону смещения тени.
  const rotationY = offsetLength > 0.001
    ? -Math.atan2(offsetZ, offsetX)
    : shadow.rotation[1];

  // Возвращаем результат функции вызывающему коду.
  return {
    position: [projectedX, groundY, projectedZ],
    rotationY,
    scale: [baseScale[0] * lengthFactor, baseScale[1], baseScale[2] * widthFactor],
  };
}


// Создаёт model matrix конкретного объекта.
// Порядок важен: translate -> rotate -> scale.
function createModelMatrix(object, timeSeconds, fixedLightPosition) {
  const model = mat4.create();

  let position = object.position;
  let rotationY = getObjectRotationY(object);
  let scale = object.scale;

  // Ветка тени: для тени используется отдельная матрица/прозрачность.
  if (object.mode === 3 && object.followTarget) {
    const shadowTransform = getProjectedShadowTransform(object, fixedLightPosition);
    position = shadowTransform.position;
    rotationY = shadowTransform.rotationY;
    scale = shadowTransform.scale;
  }

  mat4.translate(model, model, position);
  mat4.rotateY(model, model, rotationY);
  mat4.rotateX(model, model, object.rotation[0]);
  mat4.rotateZ(model, model, object.rotation[2]);
  mat4.scale(model, model, scale);

  return model;
}


// Рисует один объект сцены.
// Здесь задаются uniforms, привязываются текстуры и вызывается gl.drawElements.
function drawObject(object, projectionMatrix, viewMatrix, timeSeconds, fixedLightPosition) {
  const modelMatrix = createModelMatrix(object, timeSeconds, fixedLightPosition);
  const normalMatrix = mat3.create();

  mat3.normalFromMat4(normalMatrix, modelMatrix);

  // Активируем shader program перед передачей uniforms и рисованием.
  gl.useProgram(program);

  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniformMatrix4fv(locations.uniforms.projectionMatrix, false, projectionMatrix);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniformMatrix4fv(locations.uniforms.viewMatrix, false, viewMatrix);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniformMatrix4fv(locations.uniforms.modelMatrix, false, modelMatrix);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniformMatrix3fv(locations.uniforms.normalMatrix, false, normalMatrix);

  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform3fv(locations.uniforms.lightPosition, fixedLightPosition);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform3fv(locations.uniforms.cameraPosition, camera.position);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform3fv(locations.uniforms.objectColor, object.objectColor);

  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1f(locations.uniforms.bumpStrength, sliderValue(ui.bumpStrength, 2.85));
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1f(locations.uniforms.normalStrength, sliderValue(ui.normalStrength, 1.55));
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1f(locations.uniforms.specularStrength, sliderValue(ui.specularStrength, 0.55));
  const effectiveShadowStrength = isGlobalLightEnabled()
    ? sliderValue(ui.shadowStrength, 0.26) * 0.55
    : sliderValue(ui.shadowStrength, 0.26);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1f(locations.uniforms.shadowStrength, effectiveShadowStrength);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1i(locations.uniforms.globalLightEnabled, isGlobalLightEnabled() ? 1 : 0);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1i(locations.uniforms.mode, object.mode);

  // Выбираем texture unit, куда будет привязана следующая текстура.
  gl.activeTexture(gl.TEXTURE0);
  // WebGL делает эту текстуру активной для последующих операций.
  gl.bindTexture(gl.TEXTURE_2D, object.colorTexture);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1i(locations.uniforms.colorTexture, 0);

  // Выбираем texture unit, куда будет привязана следующая текстура.
  gl.activeTexture(gl.TEXTURE1);
  // WebGL делает эту текстуру активной для последующих операций.
  gl.bindTexture(gl.TEXTURE_2D, object.heightTexture);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1i(locations.uniforms.heightTexture, 1);

  // Выбираем texture unit, куда будет привязана следующая текстура.
  gl.activeTexture(gl.TEXTURE2);
  // WebGL делает эту текстуру активной для последующих операций.
  gl.bindTexture(gl.TEXTURE_2D, object.normalTexture);
  // Передаём uniform-параметр из JavaScript в shader.
  gl.uniform1i(locations.uniforms.normalTexture, 2);

  // Для тени включается alpha blending, для обычных объектов — нет.
  // Ветка тени: для тени используется отдельная матрица/прозрачность.
  if (object.mode === 3) {
    // Включаем WebGL-состояние для текущего прохода.
    gl.enable(gl.BLEND);
    // Настраиваем смешивание прозрачной тени с цветом пола.
    gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
    // Управляем записью в depth-buffer; для прозрачной тени запись отключается.
    gl.depthMask(false);
  } else {
    // Отключаем WebGL-состояние, чтобы оно не влияло на следующие объекты.
    gl.disable(gl.BLEND);
    // Управляем записью в depth-buffer; для прозрачной тени запись отключается.
    gl.depthMask(true);
  }

  // Привязываем VAO: WebGL узнаёт, какие буферы читать.
  gl.bindVertexArray(object.mesh.vao);
  // Команда отрисовки: GPU рисует треугольники по индексам.
  gl.drawElements(gl.TRIANGLES, object.mesh.indexCount, object.mesh.indexType, 0);
  // Привязываем VAO: WebGL узнаёт, какие буферы читать.
  gl.bindVertexArray(null);

  // Управляем записью в depth-buffer; для прозрачной тени запись отключается.
  gl.depthMask(true);
  // Отключаем WebGL-состояние, чтобы оно не влияло на следующие объекты.
  gl.disable(gl.BLEND);
}


/* ---------- 12. Render loop ---------- */

// главный цикл кадров.
// requestAnimationFrame вызывает render() снова и снова с частотой монитора.

// Подгоняет внутренний размер canvas под CSS-размер и devicePixelRatio.
// Это делает картинку чёткой на разных экранах.
function resizeCanvasToDisplaySize(canvasElement) {
  const dpr = window.devicePixelRatio || 1;

  const width = Math.max(1, Math.floor(canvasElement.clientWidth * dpr));
  const height = Math.max(1, Math.floor(canvasElement.clientHeight * dpr));

  // Условие выбирает безопасную ветку выполнения.
  if (canvasElement.width !== width || canvasElement.height !== height) {
    canvasElement.width = width;
    canvasElement.height = height;
    return true;
  }

  return false;
}

// Главная функция кадра.
// Каждый вызов обновляет анимацию, очищает экран и рисует всю сцену.
function render(now) {
  const timeSeconds = now * 0.001;

  updateSceneAnimation(timeSeconds);
  resizeCanvasToDisplaySize(canvas);

  // Задаём область canvas, куда WebGL рисует кадр.
  gl.viewport(0, 0, canvas.width, canvas.height);

  // Цвет очистки фона сцены.
  gl.clearColor(0.055, 0.065, 0.085, 1.0);
  // Начальное значение depth-buffer перед новым кадром.
  gl.clearDepth(1.0);

  // Включаем WebGL-состояние для текущего прохода.
  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);
  // Отключаем WebGL-состояние, чтобы оно не влияло на следующие объекты.
  gl.disable(gl.CULL_FACE); // OBJ может иметь обратный порядок граней, поэтому culling отключён.

  // Очищаем цветовой и depth-буфер перед отрисовкой кадра.
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  const projection = mat4.create();

  mat4.perspective(
    projection,
    45.0 * Math.PI / 180.0,
    canvas.width / canvas.height,
    0.1,
    100.0
  );

  const view = createViewMatrix();

  // Свет фиксируется один раз на кадр.
  // Теперь при вращении объектов источник света сам не "двигается".
  const fixedLightPosition = getLightPosition();

  // Сначала рисуем пол.
  // Проверка: пол рисуется только если сцена уже собрана.
  if (sceneObjects[0]) {
    drawObject(sceneObjects[0], projection, view, timeSeconds, fixedLightPosition);
  }

  // Потом рисуем тени.
  // Их положение, поворот и вытяжение считаются от Light X/Y/Z + позиции объекта.
  // Цикл рисует все тени перед основными объектами.
  for (const shadow of shadowObjects) {
    drawObject(shadow, projection, view, timeSeconds, fixedLightPosition);
  }

  // Потом рисуем сами объекты.
  // Цикл обновляет только объекты, у которых включён флаг rotates.
  for (const object of sceneObjects.slice(1)) {
    drawObject(object, projection, view, timeSeconds, fixedLightPosition);
  }

  requestAnimationFrame(render);
}


/* ---------- 13. Старт ---------- */

// Сначала асинхронно строится сцена, затем запускается первый кадр.
// Запускаем асинхронную сборку сцены.
buildScene()
  .then(() => requestAnimationFrame(render))
  .catch((error) => {
    console.error(error);
    alert(`Ошибка запуска лабораторной: ${error.message}`);
  });
