import { mat4 } from 'gl-matrix';

('use strict');

/* =========================================================
   НАСТРОЙКИ И СОСТОЯНИЕ
   ========================================================= */

const canvas = document.getElementById('glcanvas');
const gl = canvas.getContext('webgl2');

if (!gl) {
  alert('WebGL2 не поддерживается');
  throw new Error('WebGL2 not supported');
}

const modeText = document.getElementById('modeText');

// Режимы:
// 1 - каждый кубик вокруг своего центра
// 2 - весь пьедестал вокруг своего центра
// 3 - весь пьедестал вокруг глобальной оси Y через центр сцены
let currentMode = 1;

// Углы поворота
let cubesSelfRotation = [0, 0, 0, 0];
let pedestalLocalRotation = 0;
let pedestalGlobalRotation = 0;

// Скорость ручного поворота
const rotationStep = 0.12;

/* =========================================================
   ШЕЙДЕРЫ
   ========================================================= */

const vsSource = `#version 300 es
in vec3 aVertexPosition;

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

void main() {
  gl_Position = uProjectionMatrix * uViewMatrix * uModelMatrix * vec4(aVertexPosition, 1.0);
}
`;

const fsSource = `#version 300 es
precision mediump float;

uniform vec4 uColor;
out vec4 outColor;

void main() {
  outColor = uColor;
}
`;

/* =========================================================
   ОБЩИЕ ФУНКЦИИ
   ========================================================= */

function loadShader(gl, type, source) {
  const shader = gl.createShader(type);
  gl.shaderSource(shader, source);
  gl.compileShader(shader);

  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    console.error('Ошибка компиляции шейдера:', gl.getShaderInfoLog(shader));
    gl.deleteShader(shader);
    return null;
  }

  return shader;
}

function initShaderProgram(gl, vsSource, fsSource) {
  const vertexShader = loadShader(gl, gl.VERTEX_SHADER, vsSource);
  const fragmentShader = loadShader(gl, gl.FRAGMENT_SHADER, fsSource);

  const shaderProgram = gl.createProgram();
  gl.attachShader(shaderProgram, vertexShader);
  gl.attachShader(shaderProgram, fragmentShader);
  gl.linkProgram(shaderProgram);

  if (!gl.getProgramParameter(shaderProgram, gl.LINK_STATUS)) {
    console.error(
      'Ошибка линковки программы:',
      gl.getProgramInfoLog(shaderProgram)
    );
    return null;
  }

  return shaderProgram;
}

const shaderProgram = initShaderProgram(gl, vsSource, fsSource);

const programInfo = {
  program: shaderProgram,
  attribLocations: {
    vertexPosition: gl.getAttribLocation(shaderProgram, 'aVertexPosition'),
  },
  uniformLocations: {
    projectionMatrix: gl.getUniformLocation(shaderProgram, 'uProjectionMatrix'),
    viewMatrix: gl.getUniformLocation(shaderProgram, 'uViewMatrix'),
    modelMatrix: gl.getUniformLocation(shaderProgram, 'uModelMatrix'),
    color: gl.getUniformLocation(shaderProgram, 'uColor'),
  },
};

/* =========================================================
   ГЕОМЕТРИЯ КУБА
   Куб центрирован в (0,0,0), размер 1x1x1
   ========================================================= */

function initCubeBuffers(gl) {
  const positions = [
    // Front
    -0.5, -0.5, 0.5, 0.5, -0.5, 0.5, 0.5, 0.5, 0.5, -0.5, 0.5, 0.5,

    // Back
    -0.5, -0.5, -0.5, -0.5, 0.5, -0.5, 0.5, 0.5, -0.5, 0.5, -0.5, -0.5,

    // Top
    -0.5, 0.5, -0.5, -0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, 0.5, -0.5,

    // Bottom
    -0.5, -0.5, -0.5, 0.5, -0.5, -0.5, 0.5, -0.5, 0.5, -0.5, -0.5, 0.5,

    // Right
    0.5, -0.5, -0.5, 0.5, 0.5, -0.5, 0.5, 0.5, 0.5, 0.5, -0.5, 0.5,

    // Left
    -0.5, -0.5, -0.5, -0.5, -0.5, 0.5, -0.5, 0.5, 0.5, -0.5, 0.5, -0.5,
  ];

  const indices = [
    0,
    1,
    2,
    0,
    2,
    3, // front
    4,
    5,
    6,
    4,
    6,
    7, // back
    8,
    9,
    10,
    8,
    10,
    11, // top
    12,
    13,
    14,
    12,
    14,
    15, // bottom
    16,
    17,
    18,
    16,
    18,
    19, // right
    20,
    21,
    22,
    20,
    22,
    23, // left
  ];

  const positionBuffer = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(positions), gl.STATIC_DRAW);

  const indexBuffer = gl.createBuffer();
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, indexBuffer);
  gl.bufferData(
    gl.ELEMENT_ARRAY_BUFFER,
    new Uint16Array(indices),
    gl.STATIC_DRAW
  );

  return {
    position: positionBuffer,
    indices: indexBuffer,
    vertexCount: 36,
  };
}

const cubeBuffers = initCubeBuffers(gl);

/* =========================================================
   ОПИСАНИЕ ПЬЕДЕСТАЛА ИЗ 4 КУБИКОВ
   Весь пьедестал расположен не в центре сцены
   ========================================================= */

// Центр пьедестала в мировых координатах
const pedestalWorldPosition = [2.4, 0.0, -1.4];

// 4 кубика
// x, y, z здесь задаются относительно центра пьедестала
const pedestalCubes = [
  {
    name: '1 место',
    translation: [0.0, 1.0, 0.0],
    scale: [1.2, 2.0, 1.2],
    color: [1.0, 0.84, 0.0, 1.0], // золото
  },
  {
    name: '2 место',
    translation: [-1.5, 0.75, 0.0],
    scale: [1.2, 1.5, 1.2],
    color: [0.78, 0.78, 0.82, 1.0], // серебро
  },
  {
    name: '3 место',
    translation: [1.5, 0.5, 0.0],
    scale: [1.2, 1.0, 1.2],
    color: [0.72, 0.45, 0.2, 1.0], // бронза
  },
  {
    name: '4 кубик',
    translation: [3.0, 0.35, 0.0],
    scale: [1.2, 0.7, 1.2],
    color: [0.15, 0.45, 0.95, 1.0], // синий
  },
];

/* =========================================================
   РИСОВАНИЕ ОДНОГО КУБА
   ========================================================= */

function drawCube(
  gl,
  programInfo,
  buffers,
  projectionMatrix,
  viewMatrix,
  modelMatrix,
  color
) {
  gl.useProgram(programInfo.program);

  gl.bindBuffer(gl.ARRAY_BUFFER, buffers.position);
  gl.vertexAttribPointer(
    programInfo.attribLocations.vertexPosition,
    3,
    gl.FLOAT,
    false,
    0,
    0
  );
  gl.enableVertexAttribArray(programInfo.attribLocations.vertexPosition);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, buffers.indices);

  gl.uniformMatrix4fv(
    programInfo.uniformLocations.projectionMatrix,
    false,
    projectionMatrix
  );
  gl.uniformMatrix4fv(
    programInfo.uniformLocations.viewMatrix,
    false,
    viewMatrix
  );
  gl.uniformMatrix4fv(
    programInfo.uniformLocations.modelMatrix,
    false,
    modelMatrix
  );
  gl.uniform4fv(programInfo.uniformLocations.color, color);

  gl.drawElements(gl.TRIANGLES, buffers.vertexCount, gl.UNSIGNED_SHORT, 0);
}

/* =========================================================
   ПОСТРОЕНИЕ МАТРИЦЫ КУБА
   Важна правильная иерархия преобразований
   ========================================================= */

function buildCubeModelMatrix(cube, cubeIndex) {
  const modelMatrix = mat4.create();

  // 3) Поворот всего пьедестала вокруг глобальной оси Y
  // Ось проходит через центр сцены (0,0,0)
  mat4.rotateY(modelMatrix, modelMatrix, pedestalGlobalRotation);

  // Перемещаем весь пьедестал в произвольную точку сцены, НЕ в центр
  mat4.translate(modelMatrix, modelMatrix, pedestalWorldPosition);

  // 2) Поворот всего пьедестала вокруг его собственного центра
  mat4.rotateY(modelMatrix, modelMatrix, pedestalLocalRotation);

  // Переход к позиции конкретного кубика внутри пьедестала
  mat4.translate(modelMatrix, modelMatrix, cube.translation);

  // 1) Поворот отдельного кубика вокруг собственной оси Y
  mat4.rotateY(modelMatrix, modelMatrix, cubesSelfRotation[cubeIndex]);

  // Масштаб этого кубика
  mat4.scale(modelMatrix, modelMatrix, cube.scale);

  return modelMatrix;
}

/* =========================================================
   ОТРИСОВКА СЦЕНЫ
   ========================================================= */

function drawScene() {
  gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);

  gl.clearColor(0.0, 0.0, 0.0, 1.0);
  gl.clearDepth(1.0);
  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  const projectionMatrix = mat4.create();
  mat4.perspective(
    projectionMatrix,
    (45 * Math.PI) / 180,
    gl.canvas.clientWidth / gl.canvas.clientHeight,
    0.1,
    100.0
  );

  const viewMatrix = mat4.create();

  // Камера смотрит немного сверху и сбоку на сцену
  mat4.lookAt(
    viewMatrix,
    [0.0, 4.5, 11.5], // eye
    [0.0, 1.0, 0.0], // center
    [0.0, 1.0, 0.0] // up
  );

  for (let i = 0; i < pedestalCubes.length; i++) {
    const cube = pedestalCubes[i];
    const modelMatrix = buildCubeModelMatrix(cube, i);

    drawCube(
      gl,
      programInfo,
      cubeBuffers,
      projectionMatrix,
      viewMatrix,
      modelMatrix,
      cube.color
    );
  }
}

/* =========================================================
   КЛАВИАТУРА
   ========================================================= */

function updateModeText() {
  if (currentMode === 1) {
    modeText.textContent =
      'Текущий режим: 1 — поворот каждого кубика вокруг своей оси Y';
  } else if (currentMode === 2) {
    modeText.textContent =
      'Текущий режим: 2 — поворот всего пьедестала вокруг его центра';
  } else {
    modeText.textContent =
      'Текущий режим: 3 — поворот всего пьедестала вокруг глобальной оси Y';
  }
}

function rotateCurrentMode(delta) {
  if (currentMode === 1) {
    for (let i = 0; i < cubesSelfRotation.length; i++) {
      cubesSelfRotation[i] += delta;
    }
  } else if (currentMode === 2) {
    pedestalLocalRotation += delta;
  } else if (currentMode === 3) {
    pedestalGlobalRotation += delta;
  }

  drawScene();
}

window.addEventListener('keydown', (event) => {
  const key = event.key.toLowerCase();

  if (key === '1') {
    currentMode = 1;
    updateModeText();
    return;
  }

  if (key === '2') {
    currentMode = 2;
    updateModeText();
    return;
  }

  if (key === '3') {
    currentMode = 3;
    updateModeText();
    return;
  }

  if (key === 'arrowleft' || key === 'a') {
    rotateCurrentMode(-rotationStep);
    return;
  }

  if (key === 'arrowright' || key === 'd') {
    rotateCurrentMode(rotationStep);
    return;
  }

  if (key === 'r') {
    cubesSelfRotation = [0, 0, 0, 0];
    pedestalLocalRotation = 0;
    pedestalGlobalRotation = 0;
    drawScene();
  }
});

/* =========================================================
   СТАРТ
   ========================================================= */

updateModeText();
drawScene();