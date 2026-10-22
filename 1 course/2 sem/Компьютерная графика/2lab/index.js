import { mat4 } from 'gl-matrix';

('use strict');

/* =========================================================
   ИНИЦИАЛИЗАЦИЯ WEBGL
   ========================================================= */

const canvas = document.getElementById('glcanvas');
resizeCanvasToDisplaySize(canvas);
const gl = canvas.getContext('webgl2');

if (!gl) {
  alert('WebGL2 не поддерживается');
  throw new Error('WebGL2 not supported');
}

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

function initProgram(gl, vsSource, fsSource) {
  const vertexShader = loadShader(gl, gl.VERTEX_SHADER, vsSource);
  const fragmentShader = loadShader(gl, gl.FRAGMENT_SHADER, fsSource);

  const program = gl.createProgram();
  gl.attachShader(program, vertexShader);
  gl.attachShader(program, fragmentShader);
  gl.linkProgram(program);

  if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
    console.error('Ошибка линковки программы:', gl.getProgramInfoLog(program));
    return null;
  }

  return program;
}

function resizeCanvasToDisplaySize(canvas) {
  const displayWidth = canvas.clientWidth || canvas.width;
  const displayHeight = canvas.clientHeight || canvas.height;

  if (canvas.width !== displayWidth || canvas.height !== displayHeight) {
    canvas.width = displayWidth;
    canvas.height = displayHeight;
  }
}

function createArrayBuffer(gl, data) {
  const buffer = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(data), gl.STATIC_DRAW);
  return buffer;
}

function createIndexBuffer(gl, data) {
  const buffer = gl.createBuffer();
  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, buffer);
  gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, new Uint16Array(data), gl.STATIC_DRAW);
  return buffer;
}

/* =========================================================
   СОСТОЯНИЕ 3 ОКОН
   Каждое окно управляется отдельно
   ========================================================= */

const panelStates = [
  { offsetX: 0, offsetY: 0, offsetZ: 0, rotX: 0, rotY: 0, scale: 1.0 }, // окно 1
  { offsetX: 0, offsetY: 0, offsetZ: 0, rotX: 0, rotY: 0, scale: 1.0 }, // окно 2
  { offsetX: 0, offsetY: 0, offsetZ: 0, rotX: 0, rotY: 0, scale: 1.0 }, // окно 3
];

let activePanel = 0;

/* =========================================================
   ШЕЙДЕРНЫЕ ПРОГРАММЫ
   ========================================================= */

/* -------------------------
   A. Однотонные 2D-фигуры
   ------------------------- */
const vs2DMono = `#version 300 es
in vec2 aPosition;
uniform vec2 uOffset;
uniform float uScale;

void main() {
  vec2 pos = aPosition * uScale + uOffset;
  gl_Position = vec4(pos, 0.0, 1.0);
}
`;

const fs2DMono = `#version 300 es
precision mediump float;
uniform vec4 uColor;
out vec4 outColor;

void main() {
  outColor = uColor;
}
`;

const program2DMono = initProgram(gl, vs2DMono, fs2DMono);
const info2DMono = {
  program: program2DMono,
  attrib: {
    position: gl.getAttribLocation(program2DMono, 'aPosition'),
  },
  uniform: {
    offset: gl.getUniformLocation(program2DMono, 'uOffset'),
    scale: gl.getUniformLocation(program2DMono, 'uScale'),
    color: gl.getUniformLocation(program2DMono, 'uColor'),
  },
};

/* -------------------------
   B. Полосатый квадрат 2D
   ------------------------- */
const vs2DStripe = `#version 300 es
in vec2 aPosition;
out vec2 vLocalPos;

uniform vec2 uOffset;
uniform float uScale;

void main() {
  vec2 pos = aPosition * uScale + uOffset;
  gl_Position = vec4(pos, 0.0, 1.0);
  vLocalPos = aPosition;
}
`;

const fs2DStripe = `#version 300 es
precision mediump float;
in vec2 vLocalPos;
out vec4 outColor;

void main() {
  float u = (vLocalPos.x + 0.45) / 0.90;
  float stripes = floor(u * 16.0);  // меняем количество вертикальных линий 1 экран

  if (mod(stripes, 2.0) < 1.0) {
    outColor = vec4(0.10, 0.84, 0.84, 1.0);
  } else {
    outColor = vec4(1.0, 1.0, 1.0, 1.0);
  }
}
`;

const program2DStripe = initProgram(gl, vs2DStripe, fs2DStripe);
const info2DStripe = {
  program: program2DStripe,
  attrib: {
    position: gl.getAttribLocation(program2DStripe, 'aPosition'),
  },
  uniform: {
    offset: gl.getUniformLocation(program2DStripe, 'uOffset'),
    scale: gl.getUniformLocation(program2DStripe, 'uScale'),
  },
};

/* -------------------------
   C. Однотонный 3D-куб
   ------------------------- */
const vs3DMono = `#version 300 es
in vec3 aVertexPosition;

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

void main() {
  gl_Position = uProjectionMatrix * uViewMatrix * uModelMatrix * vec4(aVertexPosition, 1.0);
}
`;

const fs3DMono = `#version 300 es
precision mediump float;
uniform vec4 uColor;
out vec4 outColor;

void main() {
  outColor = uColor;
}
`;

const program3DMono = initProgram(gl, vs3DMono, fs3DMono);
const info3DMono = {
  program: program3DMono,
  attrib: {
    position: gl.getAttribLocation(program3DMono, 'aVertexPosition'),
  },
  uniform: {
    projection: gl.getUniformLocation(program3DMono, 'uProjectionMatrix'),
    view: gl.getUniformLocation(program3DMono, 'uViewMatrix'),
    model: gl.getUniformLocation(program3DMono, 'uModelMatrix'),
    color: gl.getUniformLocation(program3DMono, 'uColor'),
  },
};

/* -------------------------
   D. Процедурные 3D-кубы
   patternType:
   0 = квадратики
   1 = диагональная штриховка
   2 = горизонтальная полоска
   ------------------------- */
const vs3DProcedural = `#version 300 es
in vec3 aVertexPosition;

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

out vec3 vPosition;

void main() {
  gl_Position = uProjectionMatrix * uViewMatrix * uModelMatrix * vec4(aVertexPosition, 1.0);
  vPosition = aVertexPosition;
}
`;

const fs3DProcedural = `#version 300 es
precision mediump float;

in vec3 vPosition;

uniform int uPatternType;
out vec4 outColor;

void main() {
  if (uPatternType == 0) {
    float k = 3.0;  // меняем количество квадратиков 2 экран
    int sum = int(vPosition.x * k) + int(vPosition.y * k) + int(vPosition.z * k);
    if ((sum - (sum / 2 * 2)) == 0) {
      outColor = vec4(0.85, 0.85, 0.00, 1.0);  // жёлтый
    } else {
      outColor = vec4(0.45, 0.15, 0.00, 1.0);  // красный
    }
  } else if (uPatternType == 1) {
    float t = floor((vPosition.x + vPosition.y + vPosition.z) * 3.0);  // количество наклонных линий на диагольном кубе
    if (mod(t, 2.0) < 1.0) {
      outColor = vec4(0.15, 0.95, 0.95, 1.0);
    } else {
      outColor = vec4(0.02, 0.20, 0.55, 1.0);
    }
  } else {
    float t = floor((vPosition.y + 1.0) * 3.0); // количество горизонтальных линий на кубе
    if (mod(t, 2.0) < 1.0) {
      outColor = vec4(0.90, 0.20, 0.20, 1.0);
    } else {
      outColor = vec4(1.00, 1.00, 1.00, 1.0);
    }
  }
}
`;

const program3DProcedural = initProgram(gl, vs3DProcedural, fs3DProcedural);
const info3DProcedural = {
  program: program3DProcedural,
  attrib: {
    position: gl.getAttribLocation(program3DProcedural, 'aVertexPosition'),
  },
  uniform: {
    projection: gl.getUniformLocation(program3DProcedural, 'uProjectionMatrix'),
    view: gl.getUniformLocation(program3DProcedural, 'uViewMatrix'),
    model: gl.getUniformLocation(program3DProcedural, 'uModelMatrix'),
    patternType: gl.getUniformLocation(program3DProcedural, 'uPatternType'),
  },
};

/* -------------------------
   E. Куб с разноцветными вершинами
   ------------------------- */
const vs3DVertexColor = `#version 300 es
in vec3 aVertexPosition;
in vec4 aVertexColor;  // в каждую вершину передаётся свой цвет

uniform mat4 uProjectionMatrix;
uniform mat4 uViewMatrix;
uniform mat4 uModelMatrix;

out vec4 vColor;

void main() {
  gl_Position = uProjectionMatrix * uViewMatrix * uModelMatrix * vec4(aVertexPosition, 1.0);
  vColor = aVertexColor;
}
`;

const fs3DVertexColor = `#version 300 es
precision mediump float;

in vec4 vColor;
out vec4 outColor;

void main() {
  outColor = vColor; // Fragment shader выводит этот цвет - пиксели грани получают цвет, интерполированный между цветами вершин
}
`;

const program3DVertexColor = initProgram(gl, vs3DVertexColor, fs3DVertexColor);
const info3DVertexColor = {
  program: program3DVertexColor,
  attrib: {
    position: gl.getAttribLocation(program3DVertexColor, 'aVertexPosition'),
    color: gl.getAttribLocation(program3DVertexColor, 'aVertexColor'),
  },
  uniform: {
    projection: gl.getUniformLocation(
      program3DVertexColor,
      'uProjectionMatrix'
    ),
    view: gl.getUniformLocation(program3DVertexColor, 'uViewMatrix'),
    model: gl.getUniformLocation(program3DVertexColor, 'uModelMatrix'),
  },
};

/* =========================================================
   ГЕОМЕТРИЯ 2D
   ========================================================= */

const pentagonPositions = (() => {
  const radius = 0.58;
  const startAngle = -Math.PI / 2;
  const arr = [0.0, 0.0];

  for (let i = 0; i <= 5; i++) {
    const angle = startAngle + (i * 2.0 * Math.PI) / 5.0;
    arr.push(radius * Math.cos(angle));
    arr.push(radius * Math.sin(angle));
  }
  return arr;
})();

const pentagonBuffer = createArrayBuffer(gl, pentagonPositions);

const stripedSquareVertices = [
  -0.45, 0.45, 0.45, 0.45, -0.45, -0.45, 0.45, -0.45,
];

const stripedSquareBuffer = createArrayBuffer(gl, stripedSquareVertices);

/* =========================================================
   ГЕОМЕТРИЯ 3D-КУБА
   ========================================================= */

const cubePositions = [
  // Front
  -1.0, -1.0, 1.0, 1.0, -1.0, 1.0, 1.0, 1.0, 1.0, -1.0, 1.0, 1.0,

  // Back
  -1.0, -1.0, -1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0, -1.0, -1.0,

  // Top
  -1.0, 1.0, -1.0, -1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, -1.0,

  // Bottom
  -1.0, -1.0, -1.0, 1.0, -1.0, -1.0, 1.0, -1.0, 1.0, -1.0, -1.0, 1.0,

  // Right
  1.0, -1.0, -1.0, 1.0, 1.0, -1.0, 1.0, 1.0, 1.0, 1.0, -1.0, 1.0,

  // Left
  -1.0, -1.0, -1.0, -1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0, -1.0,
];

const cubeIndices = [
  0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7, 8, 9, 10, 8, 10, 11, 12, 13, 14, 12, 14,
  15, 16, 17, 18, 16, 18, 19, 20, 21, 22, 20, 22, 23,
];

const cubePositionBuffer = createArrayBuffer(gl, cubePositions);
const cubeIndexBuffer = createIndexBuffer(gl, cubeIndices);

const cubeVertexColors = [
  // Front
  1.0, 0.0, 0.0, 1.0, 0.0, 1.0, 0.0, 1.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 0.0,
  1.0,

  // Back
  1.0, 0.0, 1.0, 1.0, 0.0, 1.0, 1.0, 1.0, 1.0, 0.5, 0.0, 1.0, 0.5, 0.0, 1.0,
  1.0,

  // Top
  0.8, 0.8, 0.8, 1.0, 1.0, 0.3, 0.3, 1.0, 0.3, 1.0, 0.3, 1.0, 0.3, 0.3, 1.0,
  1.0,

  // Bottom
  1.0, 0.7, 0.2, 1.0, 0.2, 1.0, 0.7, 1.0, 0.7, 0.2, 1.0, 1.0, 0.9, 0.9, 0.2,
  1.0,

  // Right
  1.0, 0.4, 0.4, 1.0, 0.4, 1.0, 0.4, 1.0, 0.4, 0.4, 1.0, 1.0, 1.0, 1.0, 1.0,
  1.0,

  // Left
  0.3, 0.3, 0.3, 1.0, 0.8, 0.2, 0.2, 1.0, 0.2, 0.8, 0.2, 1.0, 0.2, 0.2, 0.8,
  1.0,
]; // вершинный буфер цветов

const cubeVertexColorBuffer = createArrayBuffer(gl, cubeVertexColors); // передача цветов через вершинный буфер

/* =========================================================
   VIEWPORT / ОКНА
   ========================================================= */

function getPanels() {
  const w = gl.canvas.width;
  const h = gl.canvas.height;
  const gap = 20;

  const size = Math.min(Math.floor((w - gap * 4) / 3), h - gap * 2);

  const y = Math.floor((h - size) / 2);

  return [
    { x: gap, y: y, width: size, height: size },
    { x: gap * 2 + size, y: y, width: size, height: size },
    { x: gap * 3 + size * 2, y: y, width: size, height: size },
  ];
}

function setupPanel(panel, isActive) {
  gl.enable(gl.SCISSOR_TEST);

  // Рамка активного окна
  gl.viewport(panel.x, panel.y, panel.width, panel.height);
  gl.scissor(panel.x, panel.y, panel.width, panel.height);
  if (isActive) {
    gl.clearColor(0.1, 0.18, 0.36, 1.0);
  } else {
    gl.clearColor(0.08, 0.08, 0.08, 1.0);
  }
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  // Внутренность окна
  gl.viewport(panel.x + 4, panel.y + 4, panel.width - 8, panel.height - 8);
  gl.scissor(panel.x + 4, panel.y + 4, panel.width - 8, panel.height - 8);
  gl.clearColor(0.0, 0.0, 0.0, 1.0);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
}

function createProjectionMatrixForPanel(panel) {
  const projectionMatrix = mat4.create();
  mat4.perspective(
    projectionMatrix,
    (45 * Math.PI) / 180,
    (panel.width - 8) / (panel.height - 8),
    0.1,
    100.0
  );
  return projectionMatrix;
}

function createViewMatrix() {
  const viewMatrix = mat4.create();
  mat4.lookAt(viewMatrix, [0.0, 0.0, 14.0], [0.0, 0.0, 0.0], [0.0, 1.0, 0.0]);
  return viewMatrix;
}

function applySceneTransform(modelMatrix, state) {
  mat4.translate(modelMatrix, modelMatrix, [
    state.offsetX,
    state.offsetY,
    state.offsetZ,
  ]);
  mat4.rotateX(modelMatrix, modelMatrix, state.rotX); // повернуть
  mat4.rotateY(modelMatrix, modelMatrix, state.rotY);
  mat4.scale(modelMatrix, modelMatrix, [state.scale, state.scale, state.scale]);
}

/* =========================================================
   ОТРИСОВКА 2D ДЛЯ ОКНА 1
   ========================================================= */

function drawPentagonInPanel(state) {
  gl.useProgram(info2DMono.program);

  gl.bindBuffer(gl.ARRAY_BUFFER, pentagonBuffer);
  gl.vertexAttribPointer(info2DMono.attrib.position, 2, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(info2DMono.attrib.position);

  gl.uniform2f(
    info2DMono.uniform.offset,
    -0.72 + state.offsetX * 0.15,
    0.55 + state.offsetY * 0.15
  );
  gl.uniform1f(info2DMono.uniform.scale, 0.28 * state.scale);
  gl.uniform4f(info2DMono.uniform.color, 1.0, 0.0, 0.0, 1.0);

  gl.drawArrays(gl.TRIANGLE_FAN, 0, pentagonPositions.length / 2);
}

function drawStripedSquareInPanel(state) {
  gl.useProgram(info2DStripe.program);

  gl.bindBuffer(gl.ARRAY_BUFFER, stripedSquareBuffer);
  gl.vertexAttribPointer(
    info2DStripe.attrib.position,
    2,
    gl.FLOAT,
    false,
    0,
    0
  );
  gl.enableVertexAttribArray(info2DStripe.attrib.position);

  gl.uniform2f(
    info2DStripe.uniform.offset,
    0.72 + state.offsetX * 0.15,
    0.55 + state.offsetY * 0.15
  );
  gl.uniform1f(info2DStripe.uniform.scale, 0.28 * state.scale);

  gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
}

/* =========================================================
   3D ОТРИСОВКА
   ========================================================= */

function drawMonoCube(panel, modelMatrix, color) {
  const projectionMatrix = createProjectionMatrixForPanel(panel);
  const viewMatrix = createViewMatrix();

  gl.useProgram(info3DMono.program);

  gl.bindBuffer(gl.ARRAY_BUFFER, cubePositionBuffer);
  gl.vertexAttribPointer(info3DMono.attrib.position, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(info3DMono.attrib.position);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, cubeIndexBuffer);

  gl.uniformMatrix4fv(info3DMono.uniform.projection, false, projectionMatrix);
  gl.uniformMatrix4fv(info3DMono.uniform.view, false, viewMatrix);
  gl.uniformMatrix4fv(info3DMono.uniform.model, false, modelMatrix);
  gl.uniform4fv(info3DMono.uniform.color, color);

  gl.drawElements(gl.TRIANGLES, 36, gl.UNSIGNED_SHORT, 0);
}

function drawProceduralCube(panel, modelMatrix, patternType) {
  const projectionMatrix = createProjectionMatrixForPanel(panel);
  const viewMatrix = createViewMatrix();

  gl.useProgram(info3DProcedural.program);

  gl.bindBuffer(gl.ARRAY_BUFFER, cubePositionBuffer);
  gl.vertexAttribPointer(
    info3DProcedural.attrib.position,
    3,
    gl.FLOAT,
    false,
    0,
    0
  );
  gl.enableVertexAttribArray(info3DProcedural.attrib.position);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, cubeIndexBuffer);

  gl.uniformMatrix4fv(
    info3DProcedural.uniform.projection,
    false,
    projectionMatrix
  );
  gl.uniformMatrix4fv(info3DProcedural.uniform.view, false, viewMatrix);
  gl.uniformMatrix4fv(info3DProcedural.uniform.model, false, modelMatrix);
  gl.uniform1i(info3DProcedural.uniform.patternType, patternType);

  gl.drawElements(gl.TRIANGLES, 36, gl.UNSIGNED_SHORT, 0);
}

function drawVertexColorCube(panel, modelMatrix) {
  const projectionMatrix = createProjectionMatrixForPanel(panel);
  const viewMatrix = createViewMatrix();

  gl.useProgram(info3DVertexColor.program);

  gl.bindBuffer(gl.ARRAY_BUFFER, cubePositionBuffer);
  gl.vertexAttribPointer(
    info3DVertexColor.attrib.position,
    3,
    gl.FLOAT,
    false,
    0,
    0
  );
  gl.enableVertexAttribArray(info3DVertexColor.attrib.position);

  gl.bindBuffer(gl.ARRAY_BUFFER, cubeVertexColorBuffer);
  gl.vertexAttribPointer(
    info3DVertexColor.attrib.color,
    4,
    gl.FLOAT,
    false,
    0,
    0
  );
  gl.enableVertexAttribArray(info3DVertexColor.attrib.color);

  gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, cubeIndexBuffer);

  gl.uniformMatrix4fv(
    info3DVertexColor.uniform.projection,
    false,
    projectionMatrix
  );
  gl.uniformMatrix4fv(info3DVertexColor.uniform.view, false, viewMatrix);
  gl.uniformMatrix4fv(info3DVertexColor.uniform.model, false, modelMatrix);

  gl.drawElements(gl.TRIANGLES, 36, gl.UNSIGNED_SHORT, 0);
}

/* =========================================================
   ОТРИСОВКА ТРЁХ ОКОН
   ========================================================= */

let lastTime = 0;
let autoAngle = 0;

function drawPanel1(panel, state) {
  drawPentagonInPanel(state);
  drawStripedSquareInPanel(state);

  const monoCubeMatrix = mat4.create();
  applySceneTransform(monoCubeMatrix, state);
  mat4.translate(monoCubeMatrix, monoCubeMatrix, [0.0, 2.6, -6.5]);
  mat4.rotateY(monoCubeMatrix, monoCubeMatrix, -0.72);
  mat4.rotateX(monoCubeMatrix, monoCubeMatrix, 0.28);
  mat4.rotateZ(monoCubeMatrix, monoCubeMatrix, 0.06);
  mat4.scale(monoCubeMatrix, monoCubeMatrix, [0.75, 0.75, 0.75]);

  drawMonoCube(panel, monoCubeMatrix, [0.52, 0.52, 0.0, 1.0]);
}

function drawPanel2(panel, state) {
  const procCube1 = mat4.create();
  applySceneTransform(procCube1, state);
  mat4.translate(procCube1, procCube1, [-3.2, 0.0, -8.0]);
  mat4.rotateY(procCube1, procCube1, autoAngle);
  mat4.rotateX(procCube1, procCube1, 0.35);
  mat4.scale(procCube1, procCube1, [0.95, 0.95, 0.95]);
  drawProceduralCube(panel, procCube1, 0);

  const procCube2 = mat4.create();
  applySceneTransform(procCube2, state);
  mat4.translate(procCube2, procCube2, [0.0, 0.0, -8.0]);
  mat4.rotateY(procCube2, procCube2, autoAngle + 0.7);
  mat4.rotateX(procCube2, procCube2, 0.35);
  mat4.scale(procCube2, procCube2, [0.95, 0.95, 0.95]);
  drawProceduralCube(panel, procCube2, 1);

  const procCube3 = mat4.create();
  applySceneTransform(procCube3, state);
  mat4.translate(procCube3, procCube3, [3.2, 0.0, -8.0]);
  mat4.rotateY(procCube3, procCube3, autoAngle + 1.2);
  mat4.rotateX(procCube3, procCube3, 0.35);
  mat4.scale(procCube3, procCube3, [0.95, 0.95, 0.95]);
  drawProceduralCube(panel, procCube3, 2);
}

function drawPanel3(panel, state) {
  const vertexColorCube = mat4.create();
  applySceneTransform(vertexColorCube, state);
  mat4.translate(vertexColorCube, vertexColorCube, [0.0, 0.0, -8.0]);
  mat4.rotateY(vertexColorCube, vertexColorCube, autoAngle);
  mat4.rotateX(vertexColorCube, vertexColorCube, 0.45);
  mat4.scale(vertexColorCube, vertexColorCube, [1.2, 1.2, 1.2]);

  drawVertexColorCube(panel, vertexColorCube);
}

function drawScene(now) {
  resizeCanvasToDisplaySize(canvas);
  now *= 0.001;
  const deltaTime = now - lastTime;
  lastTime = now;
  autoAngle += deltaTime * 0.8;

  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);

  const panels = getPanels();

  for (let i = 0; i < 3; i++) {
    setupPanel(panels[i], i === activePanel);

    if (i === 0) drawPanel1(panels[i], panelStates[i]);
    if (i === 1) drawPanel2(panels[i], panelStates[i]);
    if (i === 2) drawPanel3(panels[i], panelStates[i]);
  }

  gl.disable(gl.SCISSOR_TEST);
  requestAnimationFrame(drawScene);
}

/* =========================================================
   МЫШЬ: АКТИВНОЕ ОКНО
   ========================================================= */

canvas.addEventListener('click', (event) => {
  const rect = canvas.getBoundingClientRect();
  const x = event.clientX - rect.left;
  const yTop = event.clientY - rect.top;
  const y = canvas.height - yTop;

  const scaleX = canvas.width / rect.width;
  const scaleY = canvas.height / rect.height;

  const cx = x * scaleX;
  const cy = y * scaleY;

  const panels = getPanels();

  for (let i = 0; i < panels.length; i++) {
    const p = panels[i];
    if (cx >= p.x && cx <= p.x + p.width && cy >= p.y && cy <= p.y + p.height) {
      activePanel = i;
      break;
    }
  }
});

/* =========================================================
   КЛАВИАТУРА: УПРАВЛЯЕТ ТОЛЬКО АКТИВНЫМ ОКНОМ
   ========================================================= */

window.addEventListener('keydown', (event) => {
  const key = event.key.toLowerCase();
  const state = panelStates[activePanel];

  if (key === 'a') state.offsetX -= 0.2;
  if (key === 'd') state.offsetX += 0.2;
  if (key === 'w') state.offsetY += 0.2;
  if (key === 's') state.offsetY -= 0.2;

  if (key === 'q') state.offsetZ += 0.3;
  if (key === 'e') state.offsetZ -= 0.3;

  if (key === 'j') state.rotY -= 0.12;
  if (key === 'l') state.rotY += 0.12;
  if (key === 'i') state.rotX -= 0.12;
  if (key === 'k') state.rotX += 0.12;

  if (key === 'z') state.scale = Math.max(0.2, state.scale - 0.1);
  if (key === 'x') state.scale += 0.1;

  if (key === 'r') {
    state.offsetX = 0.0;
    state.offsetY = 0.0;
    state.offsetZ = 0.0;
    state.rotX = 0.0;
    state.rotY = 0.0;
    state.scale = 1.0;
  }
});

/* =========================================================
   СТАРТ
   ========================================================= */

requestAnimationFrame(drawScene);
