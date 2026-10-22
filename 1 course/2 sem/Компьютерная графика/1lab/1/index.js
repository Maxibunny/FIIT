
'use strict';

/* =========================================================
   ОБЩИЕ ФУНКЦИИ
   ========================================================= */

// Получение WebGL-контекста
function initWebGL(canvas) {
  let gl = null;
  try {
    gl = canvas.getContext('webgl') || canvas.getContext('experimental-webgl');
  } catch (e) {}

  if (!gl) {
    alert('Не удалось инициализировать WebGL.');
    return null;
  }

  return gl;
}

// Компиляция шейдера
function loadShader(gl, type, source) {
  const shader = gl.createShader(type);
  gl.shaderSource(shader, source);
  gl.compileShader(shader);

  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    alert('Ошибка компиляции шейдера: ' + gl.getShaderInfoLog(shader));
    gl.deleteShader(shader);
    return null;
  }

  return shader;
}

// Создание шейдерной программы
function initShaderProgram(gl, vsSource, fsSource) {
  const vertexShader = loadShader(gl, gl.VERTEX_SHADER, vsSource);
  const fragmentShader = loadShader(gl, gl.FRAGMENT_SHADER, fsSource);

  const shaderProgram = gl.createProgram();
  gl.attachShader(shaderProgram, vertexShader);
  gl.attachShader(shaderProgram, fragmentShader);
  gl.linkProgram(shaderProgram);

  if (!gl.getProgramParameter(shaderProgram, gl.LINK_STATUS)) {
    alert(
      'Не удалось инициализировать шейдерную программу: ' +
        gl.getProgramInfoLog(shaderProgram)
    );
    return null;
  }

  return shaderProgram;
}

// Функция из лекции: создать буфер и заполнить Float32Array
function makeF32ArrayBuffer(gl, array) {
  const buffer = gl.createBuffer();
  gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
  gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(array), gl.STATIC_DRAW);
  return buffer;
}

// Создание стандартной программы: позиция + цвет
function createProgramInfo(gl) {
  const vsSource = `
    attribute vec2 aVertexPosition;
    attribute vec4 aVertexColor;
    varying lowp vec4 vColor;

    void main(void) {
      gl_Position = vec4(aVertexPosition, 0.0, 1.0);
      gl_PointSize = 10.0;
      vColor = aVertexColor;
    }
  `;

  const fsSource = `
    precision mediump float;
    varying lowp vec4 vColor;

    void main(void) {
      gl_FragColor = vColor;
    }
  `;

  const shaderProgram = initShaderProgram(gl, vsSource, fsSource);

  return {
    program: shaderProgram,
    attribLocations: {
      vertexPosition: gl.getAttribLocation(shaderProgram, 'aVertexPosition'),
      vertexColor: gl.getAttribLocation(shaderProgram, 'aVertexColor'),
    },
  };
}

// Универсальная функция рисования
function drawScene(gl, programInfo, buffers, primitiveType, vertexCount) {
  gl.viewport(0, 0, gl.canvas.width, gl.canvas.height);
  gl.clearColor(0.0, 0.0, 0.0, 1.0);
  gl.clearDepth(1.0);
  gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);

  gl.useProgram(programInfo.program);

  // Подключаем буфер вершин
  gl.bindBuffer(gl.ARRAY_BUFFER, buffers.position);
  gl.vertexAttribPointer(
    programInfo.attribLocations.vertexPosition,
    2,
    gl.FLOAT,
    false,
    0,
    0
  );
  gl.enableVertexAttribArray(programInfo.attribLocations.vertexPosition);

  // Подключаем буфер цветов
  gl.bindBuffer(gl.ARRAY_BUFFER, buffers.color);
  gl.vertexAttribPointer(
    programInfo.attribLocations.vertexColor,
    4,
    gl.FLOAT,
    false,
    0,
    0
  );
  gl.enableVertexAttribArray(programInfo.attribLocations.vertexColor);

  gl.drawArrays(primitiveType, 0, vertexCount);
}

/* =========================================================
   КВАДРАТ
   ========================================================= */
(function mainSquare() {
  const canvas = document.getElementById('squareCanvas');
  const gl = initWebGL(canvas);
  if (!gl) return;

  const programInfo = createProgramInfo(gl);

  // Квадрат как на скриншоте: небольшой, по центру, бирюзовый
  const positions = [-0.42, 0.42, 0.42, 0.42, -0.42, -0.42, 0.42, -0.42];

  const colors = [
    [0.1, 0.86, 0.88, 1.0],
    [0.1, 0.86, 0.88, 1.0],
    [0.1, 0.86, 0.88, 1.0],
    [0.1, 0.86, 0.88, 1.0],
  ].flat();

  const positionBuffer = makeF32ArrayBuffer(gl, positions);
  const colorBuffer = makeF32ArrayBuffer(gl, colors);

  const buffers = {
    position: positionBuffer,
    color: colorBuffer,
  };

  drawScene(gl, programInfo, buffers, gl.TRIANGLE_STRIP, 4);
})();

/* =========================================================
   ТРЕУГОЛЬНИК
   ========================================================= */
(function mainTriangle() {
  const canvas = document.getElementById('triangleCanvas');
  const gl = initWebGL(canvas);
  if (!gl) return;

  const programInfo = createProgramInfo(gl);

  const positions = [
    [-1, -1],
    [0, 1],
    [1, -1],
  ].flat();

  const colors = [
    [1, 0, 0, 1], // слева снизу - красный
    [0, 1, 0, 1], // сверху - зеленый
    [0, 0, 1, 1], // справа снизу - синий
  ].flat();

  const positionBuffer = makeF32ArrayBuffer(gl, positions);
  const colorBuffer = makeF32ArrayBuffer(gl, colors);

  const buffers = {
    position: positionBuffer,
    color: colorBuffer,
  };

  drawScene(gl, programInfo, buffers, gl.TRIANGLES, 3);
})();

/* =========================================================
   ПРОВЕРКА ТИПОВ ПРИМИТИВОВ WEBGL
   Рисуем поддерживаемые примитивы
   ========================================================= */
(function drawSupportedPrimitivesDemo() {
  const demoData = [
    { id: 'p_points', modeName: 'POINTS' },
    { id: 'p_lines', modeName: 'LINES' },
    { id: 'p_line_strip', modeName: 'LINE_STRIP' },
    { id: 'p_line_loop', modeName: 'LINE_LOOP' },
    { id: 'p_triangles', modeName: 'TRIANGLES' },
    { id: 'p_triangle_strip', modeName: 'TRIANGLE_STRIP' },
    { id: 'p_triangle_fan', modeName: 'TRIANGLE_FAN' },
  ];

  demoData.forEach(function (item) {
    const canvas = document.getElementById(item.id);
    if (!canvas) return;

    const gl = initWebGL(canvas);
    if (!gl) return;

    // Здесь была ошибка:
    // было createColorProgram(gl), а такой функции нет.
    // Нужно использовать createProgramInfo(gl).
    const programInfo = createProgramInfo(gl);

    let positions = [];
    let colors = [];
    let mode = gl.POINTS;

    const basePoints = [
      -0.7, -0.4, -0.35, 0.5, 0.0, -0.1, 0.35, 0.55, 0.7, -0.35,
    ];

    switch (item.modeName) {
      case 'POINTS':
        positions = basePoints;
        mode = gl.POINTS;
        colors = [
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
        ].flat();
        break;

      case 'LINES':
        positions = [
          -0.7, -0.4, -0.35, 0.5,

          0.0, -0.1, 0.35, 0.55,
        ];
        mode = gl.LINES;
        colors = [
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
        ].flat();
        break;

      case 'LINE_STRIP':
        positions = basePoints;
        mode = gl.LINE_STRIP;
        colors = [
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
        ].flat();
        break;

      case 'LINE_LOOP':
        positions = basePoints;
        mode = gl.LINE_LOOP;
        colors = [
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
          [1, 1, 1, 1],
        ].flat();
        break;

      case 'TRIANGLES':
        positions = [
          -0.7, -0.5, 0.0, 0.7, 0.7, -0.5,

          -0.5, -0.2, 0.0, 0.4, 0.5, -0.2,
        ];
        mode = gl.TRIANGLES;
        colors = [
          [0.2, 0.8, 1.0, 1.0],
          [0.2, 0.8, 1.0, 1.0],
          [0.2, 0.8, 1.0, 1.0],
          [1.0, 0.6, 0.1, 1.0],
          [1.0, 0.6, 0.1, 1.0],
          [1.0, 0.6, 0.1, 1.0],
        ].flat();
        break;

      case 'TRIANGLE_STRIP':
        positions = [-0.7, 0.3, -0.4, -0.4, 0.0, 0.45, 0.35, -0.35, 0.7, 0.2];
        mode = gl.TRIANGLE_STRIP;
        colors = [
          [0.0, 1.0, 0.0, 1.0],
          [0.0, 1.0, 0.0, 1.0],
          [0.0, 1.0, 0.0, 1.0],
          [0.0, 1.0, 0.0, 1.0],
          [0.0, 1.0, 0.0, 1.0],
        ].flat();
        break;

      case 'TRIANGLE_FAN':
        positions = [
          0.0, 0.0, -0.6, -0.3, -0.2, 0.6, 0.4, 0.55, 0.7, -0.1, 0.2, -0.6,
        ];
        mode = gl.TRIANGLE_FAN;
        colors = [
          [1.0, 0.0, 1.0, 1.0],
          [1.0, 0.0, 1.0, 1.0],
          [1.0, 0.0, 1.0, 1.0],
          [1.0, 0.0, 1.0, 1.0],
          [1.0, 0.0, 1.0, 1.0],
          [1.0, 0.0, 1.0, 1.0],
        ].flat();
        break;
    }

    const positionBuffer = makeF32ArrayBuffer(gl, positions);
    const colorBuffer = makeF32ArrayBuffer(gl, colors);

    const buffers = {
      position: positionBuffer,
      color: colorBuffer,
    };

    drawScene(gl, programInfo, buffers, mode, positions.length / 2);
  });

  console.log('Поддерживаются в WebGL:');
  console.log('gl.POINTS');
  console.log('gl.LINES');
  console.log('gl.LINE_STRIP');
  console.log('gl.LINE_LOOP');
  console.log('gl.TRIANGLES');
  console.log('gl.TRIANGLE_STRIP');
  console.log('gl.TRIANGLE_FAN');

  console.log('Не поддерживаются в WebGL:');
  console.log('GL_POLYGON');
  console.log('GL_QUADS');
  console.log('GL_QUAD_STRIP');
})();

