import { mat4 } from 'gl-matrix';
('use strict');

/* =========================================================
   ОБЩИЕ ФУНКЦИИ
   ========================================================= */

function initWebGL(canvas) {
  const gl = canvas.getContext('webgl2');
  if (!gl) {
    alert('WebGL2 не поддерживается');
    return null;
  }
  return gl;
}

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

/* =========================================================
   1. МОНОТОННО ОКРАШЕННЫЙ ПРАВИЛЬНЫЙ ПЯТИУГОЛЬНИК
   ========================================================= */
(function drawPentagon() {
  const canvas = document.getElementById('pentagonCanvas');
  const gl = initWebGL(canvas);
  if (!gl) return;

  const vsSource = `#version 300 es
    in vec2 position;

    void main() {
      gl_Position = vec4(position, 0.0, 1.0);
    }
  `;

  const fsSource = `#version 300 es
    precision mediump float;
    out vec4 color;

    void main() {
      color = vec4(1.0, 0.0, 0.0, 1.0);
    }
  `;

  const program = initProgram(gl, vsSource, fsSource);
  gl.useProgram(program);

  // Правильный пятиугольник с нижней вершиной вниз
  const radius = 0.58;
  const startAngle = -Math.PI / 2; // нижняя вершина

  const positions = [0.0, 0.0];

  for (let i = 0; i <= 5; i++) {
    const angle = startAngle + (i * 2.0 * Math.PI) / 5.0;
    positions.push(radius * Math.cos(angle));
    positions.push(radius * Math.sin(angle));
  }

  const buffer = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(positions), gl.STATIC_DRAW);

  const positionLoc = gl.getAttribLocation(program, 'position');
  gl.vertexAttribPointer(positionLoc, 2, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(positionLoc);

  gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);
  gl.clearColor(0.0, 0.0, 0.0, 1.0);
  gl.clear(gl.COLOR_BUFFER_BIT);

  gl.drawArrays(gl.TRIANGLE_FAN, 0, positions.length / 2);
})();

/* =========================================================
   2. МОНОТОННО ОКРАШЕННЫЙ КУБИК
   ========================================================= */
(function drawCube() {
  const canvas = document.getElementById('cubeCanvas');
  const gl = initWebGL(canvas);
  if (!gl) return;

  const vsSource = `#version 300 es
    in vec4 aVertexPosition;
    uniform mat4 projectionMatrix;
    uniform mat4 modelViewMatrix;

    void main() {
      gl_Position = projectionMatrix * modelViewMatrix * aVertexPosition;
    }
  `;

  const fsSource = `#version 300 es
    precision mediump float;
    out vec4 color;

    void main() {
      // цвет ближе к скриншоту
      color = vec4(0.52, 0.52, 0.00, 1.0);
    }
  `;

  const program = initProgram(gl, vsSource, fsSource);
  gl.useProgram(program);

  // 24 вершины: по 4 на грань
  const positions = [
    // Front face
    -1.0, -1.0, 1.0, 1.0, -1.0, 1.0, 1.0, 1.0, 1.0, -1.0, 1.0, 1.0,

    // Back face
    -1.0, -1.0, -1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0, -1.0, -1.0,

    // Top face
    -1.0, 1.0, -1.0, -1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, 1.0, -1.0,

    // Bottom face
    -1.0, -1.0, -1.0, 1.0, -1.0, -1.0, 1.0, -1.0, 1.0, -1.0, -1.0, 1.0,

    // Right face
    1.0, -1.0, -1.0, 1.0, 1.0, -1.0, 1.0, 1.0, 1.0, 1.0, -1.0, 1.0,

    // Left face
    -1.0, -1.0, -1.0, -1.0, -1.0, 1.0, -1.0, 1.0, 1.0, -1.0, 1.0, -1.0,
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

  const positionLoc = gl.getAttribLocation(program, 'aVertexPosition');
  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.vertexAttribPointer(positionLoc, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(positionLoc);

  const projectionLoc = gl.getUniformLocation(program, 'projectionMatrix');
  const modelViewLoc = gl.getUniformLocation(program, 'modelViewMatrix');

  const projectionMatrix = mat4.create();
  mat4.perspective(
    projectionMatrix,
    (45 * Math.PI) / 180,
    gl.canvas.clientWidth / gl.canvas.clientHeight,
    0.1,
    100.0
  );

  const modelViewMatrix = mat4.create();

  // Отодвигаем куб
  mat4.translate(modelViewMatrix, modelViewMatrix, [0.0, 0.0, -6.2]);

  // Подбираем повороты ближе к образцу
  mat4.rotateY(modelViewMatrix, modelViewMatrix, -0.72);
  mat4.rotateX(modelViewMatrix, modelViewMatrix, 0.28);
  mat4.rotateZ(modelViewMatrix, modelViewMatrix, 0.06);

  // Немного увеличим, чтобы он был похож по заполнению области
  mat4.scale(modelViewMatrix, modelViewMatrix, [1.15, 1.15, 1.15]);

  gl.uniformMatrix4fv(projectionLoc, false, projectionMatrix);
  gl.uniformMatrix4fv(modelViewLoc, false, modelViewMatrix);

  gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);
  gl.clearColor(0.0, 0.0, 0.0, 1.0);
  gl.clearDepth(1.0);
  gl.enable(gl.DEPTH_TEST);
  gl.depthFunc(gl.LEQUAL);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  gl.drawElements(gl.TRIANGLES, 36, gl.UNSIGNED_SHORT, 0);
})();

/* =========================================================
   3. КВАДРАТ В ПОЛОСКУ
   ========================================================= */
(function drawStripedSquare() {
  const canvas = document.getElementById('stripeCanvas');
  const gl = initWebGL(canvas);
  if (!gl) return;

  const vsSource = `#version 300 es
    in vec3 vertexPosition;
    out vec2 vLocalPos;

    void main() {
      gl_Position = vec4(vertexPosition, 1.0);
      vLocalPos = vertexPosition.xy;
    }
  `;

  const fsSource = `#version 300 es
    precision mediump float;

    in vec2 vLocalPos;
    out vec4 color;

    void main() {
      // переводим x из [-0.45; 0.45] в [0;1]
      float u = (vLocalPos.x + 0.45) / 0.90;

      // количество полос — ближе к скриншоту
      float stripes = floor(u * 16.0);

      if (mod(stripes, 2.0) < 1.0) {
        color = vec4(0.10, 0.84, 0.84, 1.0); // бирюзовый
      } else {
        color = vec4(1.0, 1.0, 1.0, 1.0);    // белый
      }
    }
  `;

  const program = initProgram(gl, vsSource, fsSource);
  gl.useProgram(program);

  // Размер квадрата под образец
  const vertices = [
    -0.45, 0.45, 0.0, 0.45, 0.45, 0.0, -0.45, -0.45, 0.0, 0.45, -0.45, 0.0,
  ];

  const buffer = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(vertices), gl.STATIC_DRAW);

  const positionLoc = gl.getAttribLocation(program, 'vertexPosition');
  gl.vertexAttribPointer(positionLoc, 3, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(positionLoc);

  gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);
  gl.clearColor(0.0, 0.0, 0.0, 1.0);
  gl.clear(gl.COLOR_BUFFER_BIT);

  gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
})();

