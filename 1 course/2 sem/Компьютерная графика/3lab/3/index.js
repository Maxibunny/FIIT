'use strict';

/*
  Лабораторная WebGL: освещение

  Что реализовано:
  1) Точечный источник света.
  2) Линейное и квадратичное затухание.
  3) Регулируемый фоновый свет.
  4) Переключение закраски: Гуро / Фонг.
  5) Модели освещения: Ламберт, Фонг, Блинн-Фонг, Тун-шейдинг.
  6) Материалы объектов: цвет, сила блика, резкость блика.

  Важно:
  - Shading / закраска отвечает за то, ГДЕ считается освещение.
    Гуро — в вершинах.
    Фонг — в каждом пикселе.

  - Lighting / модель освещения отвечает за ФОРМУЛУ света.
    Ламберт — только диффузный свет.
    Фонг — диффузный + зеркальный блик через reflect().
    Блинн-Фонг — диффузный + зеркальный блик через halfway-вектор.
    Тун — ступенчатое мультяшное освещение.
*/

/* ============================================================
   1. Минимальная математика для матриц 4x4
   ============================================================

   WebGL сам не умеет создавать матрицы камеры, перспективы,
   поворота и масштаба. Поэтому ниже написаны простые функции.

   Здесь можно ничего не менять, если не требуется менять
   саму математику проекта.
*/

const mat4 = {
  create() {
    // Единичная матрица 4x4.
    // Она ничего не меняет: не двигает, не вращает, не масштабирует.
    return new Float32Array([
      1, 0, 0, 0,
      0, 1, 0, 0,
      0, 0, 1, 0,
      0, 0, 0, 1,
    ]);
  },

  identity(out) {
    // Сбрасываем матрицу обратно в единичную.
    out[0] = 1; out[1] = 0; out[2] = 0; out[3] = 0;
    out[4] = 0; out[5] = 1; out[6] = 0; out[7] = 0;
    out[8] = 0; out[9] = 0; out[10] = 1; out[11] = 0;
    out[12] = 0; out[13] = 0; out[14] = 0; out[15] = 1;
    return out;
  },

  perspective(out, fovy, aspect, near, far) {
    /*
      Создаём матрицу перспективной проекции.

      fovy   — угол обзора камеры.
      aspect — соотношение ширины и высоты canvas.
      near   — ближняя плоскость отсечения.
      far    — дальняя плоскость отсечения.

      Где менять:
      - В render() можно изменить Math.PI / 3 на другое значение,
        чтобы камера была более широкой или более приближенной.
    */
    const f = 1.0 / Math.tan(fovy / 2);
    const nf = 1 / (near - far);

    out[0] = f / aspect; out[1] = 0; out[2] = 0; out[3] = 0;
    out[4] = 0; out[5] = f; out[6] = 0; out[7] = 0;
    out[8] = 0; out[9] = 0; out[10] = (far + near) * nf; out[11] = -1;
    out[12] = 0; out[13] = 0; out[14] = 2 * far * near * nf; out[15] = 0;

    return out;
  },

  translate(out, a, v) {
    /*
      Перемещение объекта.

      v = [x, y, z]
      x — вправо / влево
      y — вверх / вниз
      z — ближе / дальше от камеры

      Где менять:
      - Позиции конкретных моделей задаются в loadScene().
    */
    const x = v[0], y = v[1], z = v[2];

    if (out !== a) {
      out[0] = a[0]; out[1] = a[1]; out[2] = a[2]; out[3] = a[3];
      out[4] = a[4]; out[5] = a[5]; out[6] = a[6]; out[7] = a[7];
      out[8] = a[8]; out[9] = a[9]; out[10] = a[10]; out[11] = a[11];
    }

    out[12] = a[0] * x + a[4] * y + a[8] * z + a[12];
    out[13] = a[1] * x + a[5] * y + a[9] * z + a[13];
    out[14] = a[2] * x + a[6] * y + a[10] * z + a[14];
    out[15] = a[3] * x + a[7] * y + a[11] * z + a[15];

    return out;
  },

  scale(out, a, v) {
    /*
      Масштабирование объекта.

      v = [scaleX, scaleY, scaleZ]

      В этой лабораторной используется одинаковый масштаб по всем осям:
      [s, s, s].

      Где менять:
      - Масштаб конкретных моделей задаётся в loadScene().
    */
    const x = v[0], y = v[1], z = v[2];

    out[0] = a[0] * x; out[1] = a[1] * x; out[2] = a[2] * x; out[3] = a[3] * x;
    out[4] = a[4] * y; out[5] = a[5] * y; out[6] = a[6] * y; out[7] = a[7] * y;
    out[8] = a[8] * z; out[9] = a[9] * z; out[10] = a[10] * z; out[11] = a[11] * z;
    out[12] = a[12]; out[13] = a[13]; out[14] = a[14]; out[15] = a[15];

    return out;
  },

  rotateY(out, a, rad) {
    /*
      Поворот объекта вокруг оси Y.

      rad — угол в радианах.

      Где менять:
      - Скорость вращения задаётся у каждой модели в loadScene()
        через obj.rotationSpeed.
      - Если вращение не нужно, поставь rotationSpeed = 0.
    */
    const s = Math.sin(rad);
    const c = Math.cos(rad);

    const a00 = a[0], a01 = a[1], a02 = a[2], a03 = a[3];
    const a20 = a[8], a21 = a[9], a22 = a[10], a23 = a[11];

    if (out !== a) {
      out[4] = a[4]; out[5] = a[5]; out[6] = a[6]; out[7] = a[7];
      out[12] = a[12]; out[13] = a[13]; out[14] = a[14]; out[15] = a[15];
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

  mul(out, a, b) {
    /*
      Умножение матриц.

      Используется, чтобы объединить:
      - матрицу камеры viewMatrix
      - матрицу объекта modelMatrix

      В итоге получается mvMatrix — ModelView matrix.
    */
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
};

/* ============================================================
   2. Матрица нормалей 3x3
   ============================================================

   Нормали нужны для освещения.
   Без нормалей WebGL не понимает, куда "смотрит" поверхность.

   normalFromMat4 создаёт матрицу, которая правильно преобразует
   нормали после перемещения, поворота и масштаба объекта.
*/

const mat3 = {
  create() {
    return new Float32Array([
      1, 0, 0,
      0, 1, 0,
      0, 0, 1,
    ]);
  },

  normalFromMat4(out, a) {
    const a00 = a[0], a01 = a[1], a02 = a[2];
    const a10 = a[4], a11 = a[5], a12 = a[6];
    const a20 = a[8], a21 = a[9], a22 = a[10];

    const b01 = a22 * a11 - a12 * a21;
    const b11 = -a22 * a10 + a12 * a20;
    const b21 = a21 * a10 - a11 * a20;

    let det = a00 * b01 + a01 * b11 + a02 * b21;

    if (!det) return null;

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

    return out;
  },
};

/* ============================================================
   3. Вектор 4D
   ============================================================

   Нужен для перевода позиции источника света из мировых координат
   в координаты камеры.
*/

const vec4 = {
  transformMat4(out, a, m) {
    const x = a[0], y = a[1], z = a[2], w = a[3];

    out[0] = m[0] * x + m[4] * y + m[8] * z + m[12] * w;
    out[1] = m[1] * x + m[5] * y + m[9] * z + m[13] * w;
    out[2] = m[2] * x + m[6] * y + m[10] * z + m[14] * w;
    out[3] = m[3] * x + m[7] * y + m[11] * z + m[15] * w;

    return out;
  },
};

/* ============================================================
   4. Глобальные переменные WebGL
   ============================================================ */

let gl;

// Две разные программы шейдеров.
// gouraudProgram — освещение считается в вершинном шейдере.
// phongProgram   — освещение считается во фрагментном шейдере.
let gouraudProgram = null;
let phongProgram = null;

// Сюда попадут все загруженные объекты: snowman, model2, finalBaseMesh.
let objects = [];

// Время старта нужно для анимации света и вращения моделей.
let startTime = 0;

// Основные матрицы.
const mvMatrix = mat4.create();
const pMatrix = mat4.create();
const nMatrix = mat3.create();
const viewMatrix = mat4.create();

/* ============================================================
   5. Общая GLSL-функция освещения
   ============================================================

   Это строка с кодом GLSL, которая вставляется сразу в два шейдера:
   - в Gouraud vertex shader
   - в Phong fragment shader

   Так формула освещения остаётся одинаковой, меняется только место,
   где она считается.
*/

const commonLightingFunction = `
vec3 calculateLighting(vec3 normalInput, vec3 positionEye) {
    /*
      normalInput — нормаль поверхности.
      positionEye — позиция текущей вершины/пикселя в координатах камеры.
    */

    vec3 normal = normalize(normalInput);

    // Направление от точки поверхности к точечному источнику света.
    vec3 lightDir = normalize(uLightPosition - positionEye);

    // Направление от точки поверхности к камере.
    // В eye-space камера находится в начале координат, поэтому -positionEye.
    vec3 viewDir = normalize(-positionEye);

    // Расстояние до источника света нужно для затухания.
    float distanceToLight = length(uLightPosition - positionEye);

    /*
      Формула затухания точечного источника:

      attenuation = 1 / (1 + linear * d + quadratic * d^2)

      uLinear    — линейное затухание.
      uQuadratic — квадратичное затухание.

      Эти значения приходят из HTML-слайдеров.
    */
    float attenuation = 1.0 / (
        1.0 +
        uLinear * distanceToLight +
        uQuadratic * distanceToLight * distanceToLight
    );

    /*
      Модель Ламберта:
      max(dot(normal, lightDir), 0.0)

      Если поверхность смотрит на свет — значение большое.
      Если отвернулась от света — значение 0.
    */
    float lambertTerm = max(dot(normal, lightDir), 0.0);

    // Цвет материала объекта: снеговик голубовато-белый, model2 красный и т.д.
    vec3 baseColor = uMaterialColor;

    // Фоновая составляющая. Она видна даже там, куда напрямую не попадает свет.
    vec3 ambient = uAmbientLightColor * baseColor;

    // Диффузная составляющая. Это обычное матовое освещение поверхности.
    vec3 diffuse = uDiffuseLightColor * baseColor * lambertTerm;

    // Зеркальная составляющая. По умолчанию 0, потому что у Ламберта бликов нет.
    vec3 specular = vec3(0.0);

    /*
      uLightingModel:
      0 — Lambert
      1 — Phong
      2 — Blinn-Phong
      3 — Toon shading
    */

    if (uLightingModel == 1 && lambertTerm > 0.0) {
        /*
          Модель освещения Фонга.

          reflectDir — отражённый луч света.
          Чем ближе reflectDir к viewDir, тем сильнее блик.
        */
        vec3 reflectDir = reflect(-lightDir, normal);
        float spec = pow(max(dot(reflectDir, viewDir), 0.0), uShininess);

        // uSpecularStrength регулирует силу блика.
        specular = uSpecularLightColor * spec * uSpecularStrength;
    }

    if (uLightingModel == 2 && lambertTerm > 0.0) {
        /*
          Модель Блинна-Фонга.

          Вместо отражённого луча используется halfway-вектор,
          то есть направление посередине между светом и камерой.
        */
        vec3 halfwayDir = normalize(lightDir + viewDir);
        float spec = pow(max(dot(normal, halfwayDir), 0.0), uShininess);

        specular = uSpecularLightColor * spec * uSpecularStrength;
    }

    if (uLightingModel == 3) {
        /*
          Тун-шейдинг.

          Вместо плавного lambertTerm делаем несколько ступеней:
          ярко / средне / темно.
        */
        float toon = 0.15;

        if (lambertTerm > 0.85) {
            toon = 1.0;
        } else if (lambertTerm > 0.55) {
            toon = 0.70;
        } else if (lambertTerm > 0.25) {
            toon = 0.38;
        }

        diffuse = uDiffuseLightColor * baseColor * toon;

        /*
          Для toon дополнительно делаем резкий мультяшный блик.
          step(0.55, spec) превращает плавный блик в пятно.
        */
        if (lambertTerm > 0.0) {
            vec3 halfwayDir = normalize(lightDir + viewDir);
            float spec = pow(max(dot(normal, halfwayDir), 0.0), uShininess);
            specular = uSpecularLightColor * step(0.55, spec) * 0.75 * uSpecularStrength;
        }
    }

    // Финальный цвет = фон + затухание * прямой свет.
    vec3 color = ambient + attenuation * (diffuse + specular);

    // clamp защищает от значений больше 1.0, чтобы цвет не "перегорал".
    return clamp(color, 0.0, 1.0);
}
`;

/* ============================================================
   6. Шейдеры Гуро
   ============================================================

   В Гуро освещение считается в вершинах.
   Потом цвет между вершинами интерполируется.

   Поэтому блики могут быть хуже видны или вообще пропасть,
   если блик находится между вершинами.
*/

const gouraudVS = `
attribute vec3 aVertexPosition;
attribute vec3 aVertexNormal;

uniform mat4 uMVMatrix;
uniform mat4 uPMatrix;
uniform mat3 uNMatrix;

uniform vec3 uLightPosition;
uniform vec3 uAmbientLightColor;
uniform vec3 uDiffuseLightColor;
uniform vec3 uSpecularLightColor;
uniform vec3 uMaterialColor;

uniform float uLinear;
uniform float uQuadratic;
uniform float uShininess;
uniform float uSpecularStrength;
uniform int uLightingModel;

varying vec3 vColor;

${commonLightingFunction}

void main(void) {
    // Переводим вершину из координат модели в координаты камеры.
    vec4 positionEye4 = uMVMatrix * vec4(aVertexPosition, 1.0);
    vec3 positionEye = positionEye4.xyz;

    // Переводим нормаль в координаты камеры.
    vec3 normalEye = normalize(uNMatrix * aVertexNormal);

    // Главное отличие Гуро: свет считаем прямо здесь, в vertex shader.
    vColor = calculateLighting(normalEye, positionEye);

    // Финальная позиция вершины на экране.
    gl_Position = uPMatrix * positionEye4;
}
`;

const gouraudFS = `
precision mediump float;

varying vec3 vColor;

void main(void) {
    // Fragment shader только получает уже готовый интерполированный цвет.
    gl_FragColor = vec4(vColor, 1.0);
}
`;

/* ============================================================
   7. Шейдеры Фонга
   ============================================================

   В Фонге vertex shader передаёт позицию и нормаль,
   а освещение считается уже в fragment shader для каждого пикселя.
*/

const phongVS = `
attribute vec3 aVertexPosition;
attribute vec3 aVertexNormal;

uniform mat4 uMVMatrix;
uniform mat4 uPMatrix;
uniform mat3 uNMatrix;

varying vec3 vNormal;
varying vec3 vPosition;

void main(void) {
    vec4 positionEye4 = uMVMatrix * vec4(aVertexPosition, 1.0);

    // Передаём позицию и нормаль дальше во fragment shader.
    vPosition = positionEye4.xyz;
    vNormal = normalize(uNMatrix * aVertexNormal);

    gl_Position = uPMatrix * positionEye4;
}
`;

const phongFS = `
precision mediump float;

varying vec3 vNormal;
varying vec3 vPosition;

uniform vec3 uLightPosition;
uniform vec3 uAmbientLightColor;
uniform vec3 uDiffuseLightColor;
uniform vec3 uSpecularLightColor;
uniform vec3 uMaterialColor;

uniform float uLinear;
uniform float uQuadratic;
uniform float uShininess;
uniform float uSpecularStrength;
uniform int uLightingModel;

${commonLightingFunction}

void main(void) {
    // Главное отличие Фонга: свет считаем здесь, для каждого пикселя.
    vec3 color = calculateLighting(vNormal, vPosition);
    gl_FragColor = vec4(color, 1.0);
}
`;

/* ============================================================
   8. Вспомогательные функции
   ============================================================ */

function normalizeVector(x, y, z) {
  // Приводим вектор к длине 1.
  // Это обязательно для нормалей и направлений света.
  const len = Math.hypot(x, y, z) || 1;
  return [x / len, y / len, z / len];
}

function loadOBJFromText(glContext, text, modelName) {
  /*
    Загружает OBJ-модель из строки.

    В твоём проекте модели уже лежат в JS-файлах:
    - snowmanData.js даёт window.SNOWMAN_OBJ
    - model2Data.js даёт window.MODEL2_OBJ
    - finalBaseMeshData.js даёт window.FINAL_BASE_MESH_OBJ

    Эта функция читает:
    v  — вершины
    vn — нормали
    f  — грани

    На выходе создаются WebGL-буферы:
    - positionBuffer
    - normalBuffer
  */

  const tempPositions = [];
  const tempNormals = [];
  const outPositions = [];
  const outNormals = [];

  function parseIndex(token, arrayLength) {
    /*
      OBJ использует индексы с 1, а JavaScript-массивы с 0.
      Поэтому idx - 1.

      Отрицательные индексы OBJ тоже поддерживаются.
    */
    if (!token) return undefined;

    const idx = parseInt(token, 10);

    if (Number.isNaN(idx)) return undefined;

    return idx < 0 ? arrayLength + idx : idx - 1;
  }

  const lines = text.split(/\r?\n/);

  for (const raw of lines) {
    const line = raw.trim();

    if (line === '' || line.startsWith('#')) continue;

    const parts = line.split(/\s+/);

    if (parts[0] === 'v') {
      tempPositions.push([
        parseFloat(parts[1]),
        parseFloat(parts[2]),
        parseFloat(parts[3]),
      ]);
    } else if (parts[0] === 'vn') {
      tempNormals.push(normalizeVector(
        parseFloat(parts[1]),
        parseFloat(parts[2]),
        parseFloat(parts[3])
      ));
    } else if (parts[0] === 'f') {
      /*
        Грань может быть треугольником или многоугольником.
        WebGL удобно рисует треугольники, поэтому многоугольник разбивается
        на треугольники методом веера.
      */
      const tokens = parts.slice(1);

      for (let i = 1; i < tokens.length - 1; i++) {
        const tri = [tokens[0], tokens[i], tokens[i + 1]];

        for (const t of tri) {
          const comps = t.split('/');

          const pIdx = parseIndex(comps[0], tempPositions.length);

          const nIdx = comps.length > 2 && comps[2] !== ''
            ? parseIndex(comps[2], tempNormals.length)
            : undefined;

          const pos = tempPositions[pIdx];

          if (!pos) continue;

          outPositions.push(pos[0], pos[1], pos[2]);

          if (nIdx !== undefined && tempNormals[nIdx]) {
            const n = tempNormals[nIdx];
            outNormals.push(n[0], n[1], n[2]);
          } else {
            // Если нормали нет, временно пишем нули.
            outNormals.push(0, 0, 0);
          }
        }
      }
    }
  }

  /*
    Если в OBJ нет нормалей, считаем нормали самостоятельно по граням.
    Для освещения это критично: без нормалей не будет правильного света.
  */
  let hasAnyNormal = false;

  for (let i = 0; i < outNormals.length; i++) {
    if (Math.abs(outNormals[i]) > 0.000001) {
      hasAnyNormal = true;
      break;
    }
  }

  if (!hasAnyNormal && outPositions.length > 0) {
    for (let i = 0; i < outPositions.length; i += 9) {
      const ax = outPositions[i], ay = outPositions[i + 1], az = outPositions[i + 2];
      const bx = outPositions[i + 3], by = outPositions[i + 4], bz = outPositions[i + 5];
      const cx = outPositions[i + 6], cy = outPositions[i + 7], cz = outPositions[i + 8];

      const ux = bx - ax, uy = by - ay, uz = bz - az;
      const vx = cx - ax, vy = cy - ay, vz = cz - az;

      const n = normalizeVector(
        uy * vz - uz * vy,
        uz * vx - ux * vz,
        ux * vy - uy * vx
      );

      for (let j = 0; j < 3; j++) {
        const off = i + j * 3;
        outNormals[off] = n[0];
        outNormals[off + 1] = n[1];
        outNormals[off + 2] = n[2];
      }
    }
  }

  /*
    Считаем границы модели.
    Это нужно, чтобы:
    - найти центр модели
    - автоматически подобрать масштаб
  */
  let minX = Infinity, minY = Infinity, minZ = Infinity;
  let maxX = -Infinity, maxY = -Infinity, maxZ = -Infinity;

  for (let i = 0; i < outPositions.length; i += 3) {
    const x = outPositions[i];
    const y = outPositions[i + 1];
    const z = outPositions[i + 2];

    minX = Math.min(minX, x);
    minY = Math.min(minY, y);
    minZ = Math.min(minZ, z);

    maxX = Math.max(maxX, x);
    maxY = Math.max(maxY, y);
    maxZ = Math.max(maxZ, z);
  }

  const center = [
    (minX + maxX) / 2,
    (minY + maxY) / 2,
    (minZ + maxZ) / 2,
  ];

  const maxExtent = Math.max(maxX - minX, maxY - minY, maxZ - minZ) || 1;

  /*
    Создаём буфер вершин.
    Видеокарта будет брать координаты из positionBuffer.
  */
  const positionBuffer = glContext.createBuffer();
  glContext.bindBuffer(glContext.ARRAY_BUFFER, positionBuffer);
  glContext.bufferData(
    glContext.ARRAY_BUFFER,
    new Float32Array(outPositions),
    glContext.STATIC_DRAW
  );

  /*
    Создаём буфер нормалей.
    Видеокарта будет брать нормали из normalBuffer.
  */
  const normalBuffer = glContext.createBuffer();
  glContext.bindBuffer(glContext.ARRAY_BUFFER, normalBuffer);
  glContext.bufferData(
    glContext.ARRAY_BUFFER,
    new Float32Array(outNormals),
    glContext.STATIC_DRAW
  );

  console.log(`${modelName}: vertices=${outPositions.length / 3}, maxExtent=${maxExtent}`);

  /*
    Возвращаем объект сцены.

    Где менять:
    - position, scale, color, specularStrength и rotationSpeed
      удобнее менять в loadScene(), а не здесь.
  */
  return {
    name: modelName,

    positionBuffer,
    normalBuffer,
    vertexCount: outPositions.length / 3,

    position: [0, 0, 0],
    rotationSpeed: 0.0,
    scale: 1.0,

    center,
    maxExtent,

    materialColor: [1, 1, 1],
    specularStrength: 1.0,
    shininess: 48.0,
  };
}

function resizeCanvas() {
  /*
    Подгоняет canvas под размер окна.

    devicePixelRatio нужен, чтобы картинка была чёткой
    на экранах с высокой плотностью пикселей.
  */
  const canvas = gl.canvas;
  const dpr = window.devicePixelRatio || 1;

  const width = Math.max(1, Math.floor(canvas.clientWidth * dpr));
  const height = Math.max(1, Math.floor(canvas.clientHeight * dpr));

  if (canvas.width !== width || canvas.height !== height) {
    canvas.width = width;
    canvas.height = height;
  }

  gl.viewport(0, 0, width, height);
}

function compileShader(source, type) {
  /*
    Компилирует GLSL-шейдер.

    Если в шейдере ошибка, она выводится в Console.
    Открыть Console можно через F12 → Console.
  */
  const shader = gl.createShader(type);

  gl.shaderSource(shader, source);
  gl.compileShader(shader);

  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    console.error('Ошибка компиляции шейдера:', gl.getShaderInfoLog(shader));
    console.error(source);
    gl.deleteShader(shader);
    return null;
  }

  return shader;
}

function initShadersProgram(vertexSource, fragmentSource) {
  /*
    Создаёт WebGL-программу из двух шейдеров:
    - vertex shader
    - fragment shader
  */
  const vertexShader = compileShader(vertexSource, gl.VERTEX_SHADER);
  const fragmentShader = compileShader(fragmentSource, gl.FRAGMENT_SHADER);

  if (!vertexShader || !fragmentShader) return null;

  const program = gl.createProgram();

  gl.attachShader(program, vertexShader);
  gl.attachShader(program, fragmentShader);
  gl.linkProgram(program);

  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
    console.error('Ошибка линковки программы:', gl.getProgramInfoLog(program));
    gl.deleteProgram(program);
    return null;
  }

  return program;
}

function getLightingModelValue() {
  /*
    Переводим значение из HTML select в число для шейдера.

    В GLSL удобнее проверять int:
    0 — Lambert
    1 — Phong
    2 — Blinn-Phong
    3 — Toon
  */
  const modelMap = {
    lambert: 0,
    phong: 1,
    blinn: 2,
    toon: 3,
  };

  return modelMap[document.getElementById('model').value] ?? 0;
}

function setText(id, text) {
  // Безопасно меняем текст у элемента интерфейса.
  const el = document.getElementById(id);

  if (el) {
    el.textContent = text;
  }
}

function updateLabels() {
  /*
    Обновляет цифры рядом со слайдерами.
    Например, чтобы рядом с "Сила блика" было видно 1.50.
  */
  const linear = parseFloat(document.getElementById('linear').value);
  const quadratic = parseFloat(document.getElementById('quadratic').value);
  const ambient = parseFloat(document.getElementById('ambient').value);
  const shininess = parseFloat(document.getElementById('shininess').value);
  const specular = parseFloat(document.getElementById('specular').value);

  setText('linearValue', linear.toFixed(2));
  setText('quadraticValue', quadratic.toFixed(2));
  setText('ambientValue', ambient.toFixed(2));
  setText('shininessValue', shininess.toFixed(0));
  setText('specularValue', specular.toFixed(2));
}

function setupLightsAndUniforms(program) {
  /*
    Передаёт параметры света в активный шейдер.

    Uniform-переменные — это значения, которые одинаковы
    для всех вершин/пикселей в текущем draw call.
  */
  const time = (performance.now() - startTime) * 0.001;
  const animateLight = document.getElementById('animateLight').checked;

  /*
    Позиция точечного источника света в мировых координатах.

    Где менять:
    - Если хочешь другую траекторию света, меняй формулы в lightWorld.
    - Если нужен статичный свет, сними галочку в интерфейсе
      или измени вторую часть после двоеточия.
  */
  const lightWorld = animateLight
    ? [
        Math.sin(time * 0.9) * 3.2,
        2.7 + Math.sin(time * 1.4) * 0.5,
        -5.2 + Math.cos(time * 0.9) * 1.2,
      ]
    : [0.0, 3.0, -5.2];

  /*
    Переводим позицию света в координаты камеры,
    потому что позиции объектов в шейдере тоже считаются в eye-space.
  */
  const lightEye4 = vec4.transformMat4(
    [],
    [lightWorld[0], lightWorld[1], lightWorld[2], 1.0],
    viewMatrix
  );

  const lightEye = [lightEye4[0], lightEye4[1], lightEye4[2]];

  /*
    Берём значения со слайдеров.
  */
  const ambientVal = parseFloat(document.getElementById('ambient').value);
  const linearVal = parseFloat(document.getElementById('linear').value);
  const quadVal = parseFloat(document.getElementById('quadratic').value);

  /*
    Где менять цвет света:
    - uDiffuseLightColor — цвет основного света.
    - uSpecularLightColor — цвет блика.
    Сейчас свет тёплый, а блик белый.
  */
  gl.uniform3fv(gl.getUniformLocation(program, 'uLightPosition'), lightEye);
  gl.uniform3fv(gl.getUniformLocation(program, 'uAmbientLightColor'), [
    ambientVal,
    ambientVal,
    ambientVal,
  ]);
  gl.uniform3fv(gl.getUniformLocation(program, 'uDiffuseLightColor'), [1.0, 0.96, 0.86]);
  gl.uniform3fv(gl.getUniformLocation(program, 'uSpecularLightColor'), [1.0, 1.0, 1.0]);

  gl.uniform1f(gl.getUniformLocation(program, 'uLinear'), linearVal);
  gl.uniform1f(gl.getUniformLocation(program, 'uQuadratic'), quadVal);
  gl.uniform1i(gl.getUniformLocation(program, 'uLightingModel'), getLightingModelValue());
}

function setupMaterialUniforms(program, obj) {
  /*
    Передаёт материал конкретного объекта.

    У каждого объекта свой цвет и своя сила блика.
    Глобальные слайдеры дополнительно умножаются на свойства объекта.
  */
  const globalSpecular = parseFloat(document.getElementById('specular').value);
  const globalShininess = parseFloat(document.getElementById('shininess').value);

  gl.uniform3fv(gl.getUniformLocation(program, 'uMaterialColor'), obj.materialColor);

  /*
    Итоговая сила блика:
    сила блика объекта * значение общего слайдера.
  */
  gl.uniform1f(
    gl.getUniformLocation(program, 'uSpecularStrength'),
    obj.specularStrength * globalSpecular
  );

  /*
    Резкость блика:
    - маленькое значение: широкий мягкий блик
    - большое значение: маленький резкий блик
  */
  gl.uniform1f(gl.getUniformLocation(program, 'uShininess'), globalShininess);
}

function drawObject(program, obj, time) {
  /*
    Рисует один объект сцены.
  */

  const modelMatrix = mat4.create();

  /*
    1) Перемещаем объект.
    Где менять:
    - obj.position задаётся в loadScene().
  */
  mat4.translate(modelMatrix, modelMatrix, obj.position || [0, 0, 0]);

  /*
    2) Вращаем объект вокруг Y.
    Где менять:
    - obj.rotationSpeed задаётся в loadScene().
  */
  mat4.rotateY(modelMatrix, modelMatrix, time * (obj.rotationSpeed || 0));

  /*
    3) Масштабируем объект.
    Где менять:
    - obj.scale задаётся в loadScene().
  */
  const s = obj.scale || 1.0;
  mat4.scale(modelMatrix, modelMatrix, [s, s, s]);

  /*
    4) Сдвигаем модель так, чтобы её центр был в центре объекта.
    Это помогает нормально расставить разные OBJ-модели на сцене.
  */
  if (obj.center) {
    mat4.translate(modelMatrix, modelMatrix, [
      -obj.center[0],
      -obj.center[1],
      -obj.center[2],
    ]);
  }

  /*
    ModelView matrix = View matrix * Model matrix.
    То есть объект переводится в координаты камеры.
  */
  mat4.mul(mvMatrix, viewMatrix, modelMatrix);

  /*
    Передаём матрицы в шейдеры.
  */
  gl.uniformMatrix4fv(gl.getUniformLocation(program, 'uMVMatrix'), false, mvMatrix);

  mat3.normalFromMat4(nMatrix, mvMatrix);
  gl.uniformMatrix3fv(gl.getUniformLocation(program, 'uNMatrix'), false, nMatrix);

  gl.uniformMatrix4fv(gl.getUniformLocation(program, 'uPMatrix'), false, pMatrix);

  /*
    Передаём материал объекта: цвет, сила блика, резкость.
  */
  setupMaterialUniforms(program, obj);

  /*
    Подключаем буфер вершин к attribute aVertexPosition.
  */
  const posLoc = gl.getAttribLocation(program, 'aVertexPosition');

  gl.bindBuffer(gl.ARRAY_BUFFER, obj.positionBuffer);
  gl.vertexAttribPointer(posLoc, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(posLoc);

  /*
    Подключаем буфер нормалей к attribute aVertexNormal.
  */
  const normLoc = gl.getAttribLocation(program, 'aVertexNormal');

  gl.bindBuffer(gl.ARRAY_BUFFER, obj.normalBuffer);
  gl.vertexAttribPointer(normLoc, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(normLoc);

  /*
    Рисуем треугольники.
    vertexCount — количество вершин после разбора OBJ.
  */
  gl.drawArrays(gl.TRIANGLES, 0, obj.vertexCount);
}

/* ============================================================
   9. Настройка сцены
   ============================================================

   Это главный блок, где тебе чаще всего нужно что-то менять:
   - позиции моделей
   - размеры моделей
   - цвета материалов
   - силу бликов
   - скорость вращения
*/

async function loadScene() {
  /*
    Загружаем три модели из глобальных переменных.
    Эти переменные создаются файлами:
    snowmanData.js, model2Data.js, finalBaseMeshData.js.
  */
  const snowman = loadOBJFromText(gl, window.SNOWMAN_OBJ, 'snowman');
  const model2 = loadOBJFromText(gl, window.MODEL2_OBJ, 'model2');
  const model3 = loadOBJFromText(gl, window.FINAL_BASE_MESH_OBJ, 'finalBaseMesh');

  /*
    Позиции моделей.

    Формат:
    [x, y, z]

    x — влево/вправо
    y — вверх/вниз
    z — глубина

    В WebGL камера смотрит в сторону отрицательного Z.
    Поэтому z = -9.5 означает "поставить объект перед камерой".
  */
  snowman.position = [-3.0, 0.0, -9.5];
  model2.position = [0.0, 0.0, -9.5];
  model3.position = [3.0, 0.0, -9.5];

  /*
    Масштаб моделей.

    2.25 — желаемый размер объекта на сцене.
    maxExtent — максимальный размер исходной OBJ-модели.

    Где менять:
    - Увеличь 2.25, если хочешь сделать объекты больше.
    - Уменьши 2.25, если хочешь сделать объекты меньше.
  */
  snowman.scale = 2.25 / snowman.maxExtent;
  model2.scale = 2.25 / model2.maxExtent;
  model3.scale = 2.25 / model3.maxExtent;

  /*
    Цвета материалов.

    Формат RGB:
    [red, green, blue]
    Каждый канал от 0.0 до 1.0.

    Примеры:
    [1.0, 0.0, 0.0] — красный
    [0.0, 1.0, 0.0] — зелёный
    [0.0, 0.0, 1.0] — синий
    [1.0, 1.0, 1.0] — белый
  */
  snowman.materialColor = [0.92, 0.97, 1.0];
  model2.materialColor = [1.0, 0.36, 0.24];
  model3.materialColor = [0.24, 0.72, 1.0];

  /*
    Индивидуальная сила блика у каждой модели.

    Чем больше число, тем сильнее блик.
    Но итоговая сила ещё умножается на общий HTML-слайдер "Сила блика".
  */
  snowman.specularStrength = 1.8;
  model2.specularStrength = 1.4;
  model3.specularStrength = 1.6;

  /*
    Скорость вращения моделей.

    0.25  — медленно вправо.
    -0.35 — медленно в другую сторону.
    0     — объект не вращается.
  */
  snowman.rotationSpeed = 0.25;
  model2.rotationSpeed = -0.35;
  model3.rotationSpeed = 0.42;

  objects = [snowman, model2, model3];
}

/* ============================================================
   10. Основной цикл рендера
   ============================================================ */

function render() {
  /*
    Эта функция вызывается каждый кадр.
  */

  updateLabels();
  resizeCanvas();

  /*
    Очищаем экран.

    Где менять цвет фона:
    gl.clearColor(r, g, b, a)

    Сейчас фон почти чёрно-синий.
  */
  gl.clearColor(0.025, 0.028, 0.04, 1.0);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  /*
    Обновляем перспективу камеры.
  */
  const aspect = gl.canvas.width / gl.canvas.height;

  mat4.perspective(
    pMatrix,
    Math.PI / 3,
    aspect,
    0.1,
    100.0
  );

  /*
    Камера пока стоит в начале координат.
    Объекты вынесены вперёд через z = -9.5.
  */
  mat4.identity(viewMatrix);

  /*
    Выбираем программу в зависимости от HTML-select.

    gouraud — закраска Гуро.
    phong   — закраска Фонга.
  */
  const shading = document.getElementById('shading').value;
  const program = shading === 'gouraud' ? gouraudProgram : phongProgram;

  gl.useProgram(program);

  /*
    Передаём свет в выбранную программу.
  */
  setupLightsAndUniforms(program);

  /*
    Рисуем все объекты.
  */
  const time = (performance.now() - startTime) * 0.001;

  for (const obj of objects) {
    drawObject(program, obj, time);
  }

  /*
    Просим браузер вызвать render() снова на следующем кадре.
  */
  requestAnimationFrame(render);
}

/* ============================================================
   11. Инициализация проекта
   ============================================================ */

async function init() {
  const canvas = document.getElementById('glcanvas');

  /*
    Получаем WebGL-контекст.
    Если браузер не поддерживает WebGL, дальше работать не получится.
  */
  gl = canvas.getContext('webgl');

  if (!gl) {
    alert('WebGL не поддерживается этим браузером');
    return;
  }

  /*
    Включаем проверку глубины.
    Без этого дальние треугольники могли бы рисоваться поверх ближних.
  */
  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);

  /*
    Компилируем две программы:
    - для закраски Гуро
    - для закраски Фонга
  */
  gouraudProgram = initShadersProgram(gouraudVS, gouraudFS);
  phongProgram = initShadersProgram(phongVS, phongFS);

  if (!gouraudProgram || !phongProgram) {
    alert('Ошибка компиляции шейдеров. Открой Console в DevTools.');
    return;
  }

  /*
    Загружаем модели и задаём им материалы.
  */
  await loadScene();

  /*
    Запоминаем время старта и запускаем render loop.
  */
  startTime = performance.now();
  requestAnimationFrame(render);
}

/*
  Запускаем init() после загрузки страницы.
*/
window.addEventListener('load', init);