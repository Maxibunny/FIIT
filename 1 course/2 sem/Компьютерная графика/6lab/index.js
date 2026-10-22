'use strict';

/*
  Коротко по структуре файла:
  - блоки 1–7: настройка WebGL, шейдеры, буферы и служебные функции;
  - блоки 8–16: сами эффекты частиц;
  - блок 15: сравнение обычной отрисовки и instancing;
  - блок 17: переключение эффектов кнопками и клавишами 1–7;
  - блоки 18–22: передача данных в GPU и главный render-loop.

  Самые частые места для изменения:
  - количество частиц: MAX_PARTICLES, OPT_COUNT и циклы внутри init/update эффектов;
  - внешний вид частиц: particleFragmentShaderSource;
  - движение частиц: функции spawn() и update() внутри каждого эффекта;
  - размер экрана: style.css, #glcanvas и #fpsGraphCanvas.
*/


/* =========================================================
   0. КАК ЗАЩИЩАТЬ ЭТУ ЛАБОРАТОРНУЮ
   =========================================================

   Главная идея.
   Система частиц — это не одна сложная модель, а много простых элементов.
   Каждый элемент хранит состояние: позицию, скорость, ускорение, жизнь,
   размер, цвет, прозрачность, форму и поворот.

   Общий жизненный цикл частицы:
   1) spawn/init  — частица рождается в эмиттере и получает случайные параметры;
   2) update      — каждый кадр меняются position/velocity/life/size/alpha;
   3) die/respawn — частица исчезает или сразу перерождается, чтобы эффект не кончался.

   Эмиттер — это источник появления частиц.
    Например:
    для бенгальского огня — центр, откуда летят искры;
    для снега — верхняя область экрана, откуда падают снежинки;
    для дыма — нижняя точка/область, откуда поднимается дым.

   В этой работе всё сделано в 2D clip-space WebGL:
   x и y лежат примерно в диапазоне [-1; 1], z не используется.
   Поэтому это НЕ 3D-модели, а экранные 2D point-sprite/quad частицы.

   Что выступает частицами:
   - эффекты 1–6: GL_POINTS; каждая частица = одна вершина;
   - форма частицы НЕ PNG-текстура, а процедурный рисунок во fragment shader;
   - размер задаётся через gl_PointSize = aSize;
   - следы бенгальского огня: отдельные линии GL_LINES по истории координат;
   - оптимизация 7: квадрат-спрайт из 4 вершин, сначала 5000 draw calls,
     потом тот же квадрат рисуется 5000 раз одним drawArraysInstanced.

   Законы движения по эффектам:
   1) Бенгальский огонь:
      точечный эмиттер в центре; искры летят радиально, тормозятся,
      слегка дрожат от sin/cos-турбулентности, гаснут и перезапускаются.
   2) Дым:
      эмиттер снизу; частицы поднимаются, расширяются, закручиваются,
      прозрачность растёт/падает по sin(age * PI).
   3) Снег:
      линейный верхний эмиттер; снежинки падают вниз, дрейфуют от ветра,
      вращаются и перезапускаются сверху.
   4) Пар:
      пять точечных/линейных источников снизу; частицы идут вверх,
      расширяются, изгибаются вокруг streamX по синусоидальной траектории.
   5) Фейерверк:
      сначала ракета летит вверх; при смерти вызывает sub-emitter explode(),
      который создаёт искры разных паттернов, цветов и сроков жизни.
   6) Туманность:
      частицы размещаются по спиральным рукавам, вращаются вокруг центра,
      пульсируют и создают светящееся газовое облако.
   7) Оптимизация:
      5000 частиц имеют жизнь, альфу, размер, скорость и перерождение;
      сравнивается способ отрисовки, а не физика.

   Режимы смешивания:
   - additive = gl.blendFunc(gl.SRC_ALPHA, gl.ONE)
     Новая частица прибавляет свет к уже нарисованному цвету.
     Используется для искр, фейерверка и туманности.
   - alpha = gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA)
     Частица смешивается с фоном по прозрачности.
     Используется для дыма, снега и пара.

   Статус / клавиши / лимит FPS:
   - статус "Клавиши: 1–7" означает, что эффекты можно переключать кнопками 1..7;
   - "FPS: максимум браузера/монитора" означает native requestAnimationFrame;
   - лимит 30/60/120 FPS не ускоряет монитор, а только ограничивает частоту кадров;
   - если монитор/браузер отдаёт 60 FPS, то 120 FPS физически не появится.

   Как идёт выполнение программы:
   START -> setActiveEffect('sparkler') -> requestAnimationFrame(render)
   render() каждый кадр:
   - считает dt и FPS;
   - обновляет активный эффект activeEffect.update(...);
   - заполняет GPU-буферы;
   - выбирает blending;
   - рисует частицы;
   - снова вызывает requestAnimationFrame(render).
*/

/* =========================================================
   1. CANVAS И WEBGL2
   ========================================================= */

// Главный WebGL-canvas: на нём рисуются все визуальные эффекты частиц.
const canvas = document.getElementById('glcanvas');
// WebGL2-контекст: через него создаём шейдеры, буферы, VAO и draw calls.
const gl = canvas.getContext('webgl2');

if (!gl) {
  throw new Error('WebGL2 не поддерживается этим браузером.');
}

// Стартовый размер canvas. Дальше размер автоматически берётся из CSS в resizeCanvasToDisplaySize().
// Если нужно вручную изменить размер рабочей области, меняй CSS у #glcanvas, а не эти строки.
canvas.width = 980;
canvas.height = 520;

// Второй canvas нужен только для анализа оптимизации: столбцы + линейные графики.
const graphCanvas = document.getElementById('fpsGraphCanvas');
// 2D-контекст проще использовать для подписей, карточек и графиков производительности.
const graphCtx = graphCanvas.getContext('2d');

// Canvas для графика оптимизации. Он нужен только на экране 7.
// Размер тоже подстраивается под CSS в resizeCanvasToDisplaySize().
graphCanvas.width = 980;
graphCanvas.height = 120;


/* =========================================================
   2. UI
   ========================================================= */

// Все кнопки эффектов справа: data-effect определяет, какой объект эффекта включить.
const buttons = Array.from(document.querySelectorAll('.effect-btn'));

// Ниже идут ссылки на элементы UI, куда каждый кадр выводится состояние программы.
const effectNameElement = document.getElementById('effectName');
const effectDescriptionElement = document.getElementById('effectDescription');
const particleCountElement = document.getElementById('particleCount');
const fpsCounterElement = document.getElementById('fpsCounter');
const liveFpsCounterElement = document.getElementById('liveFpsCounter');
const blendInfoElement = document.getElementById('blendInfo');
const screenInfoElement = document.getElementById('screenInfo');

// Селектор лимита FPS используется только на пункте 7, чтобы сравнение было управляемым.
const fpsModeSelect = document.getElementById('fpsModeSelect');
const restartBenchmarkButton = document.getElementById('restartBenchmarkButton');
const sidePanelElement = document.querySelector('.side-panel');

// Добавляет CSS прямо из JS: так не нужно менять style.css, а экран 7 становится компактным.
function injectOptimizationUiStyles() {
  if (document.getElementById('optimizationUiStyles')) {
    return;
  }

  const fpsControlCardElement = fpsModeSelect ? fpsModeSelect.closest('.control-card') : null;

  if (fpsControlCardElement) {
    fpsControlCardElement.classList.add('fps-control-card', 'hidden');
  }

  if (fpsModeSelect) {
    const label = document.querySelector('label[for="fpsModeSelect"]');

    if (label) {
      label.textContent = 'Лимит FPS для теста 7';
    }
  }

  const style = document.createElement('style');
  style.id = 'optimizationUiStyles';
  style.textContent = `
    .fps-control-card.hidden,
    body:not(.optimize-mode) .fps-control-card {
      display: none !important;
    }

    body.optimize-mode {
      overflow: hidden;
    }

    body.optimize-mode .app {
      height: 100vh;
      padding: 8px;
      gap: 8px;
      grid-template-columns: minmax(0, 1fr) 318px;
      overflow: hidden;
    }

    body.optimize-mode .work-area {
      height: calc(100vh - 16px);
      min-height: 0;
      overflow: hidden;
      display: grid;
      grid-template-rows: minmax(220px, 1fr) 330px;
      gap: 8px;
    }

    body.optimize-mode #glcanvas,
    body.optimize-mode #fpsGraphCanvas {
      min-height: 0;
      border-radius: 15px;
      box-shadow: 0 18px 60px rgba(0,0,0,0.34), inset 0 0 0 1px rgba(255,255,255,0.08);
    }

    body.optimize-mode #fpsGraphCanvas {
      display: block;
      height: 100%;
      background: #0f1724;
    }

    body.optimize-mode .side-panel {
      height: calc(100vh - 16px);
      min-height: 0;
      overflow: hidden;
      padding: 9px;
      gap: 7px;
    }

    body.optimize-mode .buttons {
      gap: 5px;
    }

    body.optimize-mode .effect-btn {
      min-height: 28px;
      padding: 5px 9px;
      border-radius: 10px;
      font-size: 11px;
      line-height: 1.05;
    }

    body.optimize-mode .control-card {
      padding: 8px;
      gap: 7px;
      border-radius: 13px;
    }

    body.optimize-mode #fpsModeSelect,
    body.optimize-mode #restartBenchmarkButton {
      min-height: 34px;
      border-radius: 10px;
      font-size: 12px;
    }

    body.optimize-mode .stats {
      gap: 4px;
      padding-top: 7px;
      font-size: 11px;
      border-color: rgba(125, 255, 155, 0.16);
    }

    body.optimize-mode .stats div {
      grid-template-columns: 62px 1fr;
      gap: 5px;
    }

    body.optimize-mode #screenInfo {
      color: #dbeafe;
      font-size: 11px;
      line-height: 1.2;
    }

    body.optimize-mode #effectDescription {
      margin: 0;
      padding: 8px 9px;
      border-radius: 12px;
      font-size: 11px;
      line-height: 1.27;
      max-height: 116px;
      overflow: hidden;
    }

    .optimization-info-card.hidden,
    .effect-reference-card.hidden {
      display: none !important;
    }

    .optimization-info-card,
    .effect-reference-card {
      display: block;
      margin: 0;
      padding: 10px 11px;
      border-radius: 13px;
      background: rgba(255, 255, 255, 0.052);
      border: 1px solid rgba(255, 255, 255, 0.1);
      color: rgba(245, 247, 251, 0.88);
      font-size: 12px;
      line-height: 1.36;
    }

    .effect-reference-card__title,
    .optimization-info-card__title {
      margin-bottom: 7px;
      color: #ffd27a;
      font-weight: 800;
      font-size: 12px;
      letter-spacing: 0.02em;
      text-transform: uppercase;
    }

    .effect-reference-card__section {
      margin-top: 8px;
    }

    .effect-reference-card__section:first-of-type {
      margin-top: 0;
    }

    .effect-reference-card__section-title {
      color: #93c5fd;
      font-weight: 800;
      font-size: 11px;
      margin-bottom: 3px;
    }

    .effect-reference-card__section-text {
      color: rgba(226, 232, 240, 0.82);
      font-size: 11.5px;
      line-height: 1.35;
    }

    .optimization-info-card__row {
      display: grid;
      gap: 3px;
    }

    .optimization-info-card__label {
      color: #93c5fd;
      font-weight: 800;
      font-size: 11px;
    }

    .optimization-info-card__value {
      color: rgba(226, 232, 240, 0.82);
      font-size: 11.5px;
      line-height: 1.35;
    }

    body.optimize-mode .optimization-info-card,
    body.optimize-mode .effect-reference-card {
      padding: 8px 9px;
      border-radius: 12px;
      font-size: 10.5px;
      line-height: 1.24;
      max-height: 122px;
      overflow: auto;
    }

    body.optimize-mode .effect-reference-card__title,
    body.optimize-mode .optimization-info-card__title {
      margin-bottom: 5px;
      font-size: 10.5px;
    }

    body.optimize-mode .effect-reference-card__section {
      margin-top: 5px;
    }

    body.optimize-mode .effect-reference-card__section-title,
    body.optimize-mode .effect-reference-card__section-text,
    body.optimize-mode .optimization-info-card__label,
    body.optimize-mode .optimization-info-card__value {
      font-size: 10px;
      line-height: 1.22;
    }

    @media (max-height: 780px) {
      body.optimize-mode .app {
        padding: 6px;
        gap: 6px;
        grid-template-columns: minmax(0, 1fr) 292px;
      }

      body.optimize-mode .work-area {
        height: calc(100vh - 12px);
        grid-template-rows: minmax(200px, 1fr) 300px;
        gap: 6px;
      }

      body.optimize-mode .side-panel {
        height: calc(100vh - 12px);
        padding: 7px;
        gap: 6px;
      }

      body.optimize-mode .effect-btn {
        min-height: 25px;
        padding: 4px 7px;
        font-size: 10.5px;
      }

      body.optimize-mode .control-card {
        padding: 7px;
        gap: 6px;
      }

      body.optimize-mode .stats {
        font-size: 10.5px;
        gap: 3px;
      }

      body.optimize-mode .stats div {
        grid-template-columns: 58px 1fr;
      }

      body.optimize-mode #effectDescription {
        font-size: 10.5px;
        line-height: 1.22;
        max-height: 90px;
      }
    }

    @media (max-height: 650px) {
      body.optimize-mode .work-area {
        grid-template-rows: minmax(175px, 1fr) 265px;
      }

      body.optimize-mode .effect-btn {
        min-height: 22px;
        font-size: 10px;
      }

      body.optimize-mode .control-card,
      body.optimize-mode #effectDescription {
        padding: 6px;
      }
    }
  `;

  document.head.appendChild(style);
}

// Создаёт справа короткую карточку-подсказку только для экрана оптимизации.
function createOptimizationInfoCard() {
  if (!sidePanelElement || document.getElementById('optimizationInfoCard')) {
    return;
  }

  const card = document.createElement('div');
  card.id = 'optimizationInfoCard';
  card.className = 'optimization-info-card hidden';
  card.innerHTML = `
    <div class="optimization-info-card__title">Экран 7</div>
    <div class="optimization-info-card__row">
      <span class="optimization-info-card__label">Анализ</span>
      <span class="optimization-info-card__value">сравниваем draw calls и ms/кадр: 5000 отдельных вызовов против 1 instanced-вызова.</span>
    </div>
  `;

  sidePanelElement.appendChild(card);
}

// Показывает/скрывает карточку анализа при переходе на пункт 7 и обратно.
function syncOptimizationInfoCard(isOptimizeMode) {
  const card = document.getElementById('optimizationInfoCard');

  if (card) {
    card.classList.toggle('hidden', !isOptimizeMode);
  }
}

// Показывает блок лимита FPS только в режиме optimize, на эффектах 1–6 он не нужен.
function syncOptimizationControls(isOptimizeMode) {
  const fpsControlCardElement = fpsModeSelect ? fpsModeSelect.closest('.control-card') : null;

  if (fpsControlCardElement) {
    fpsControlCardElement.classList.toggle('hidden', !isOptimizeMode);
  }
}

// Создаёт общий справочный блок: туда подставляется теория по выбранному эффекту.
function createEffectReferenceCard() {
  if (!sidePanelElement || document.getElementById('effectReferenceCard')) {
    return;
  }

  const card = document.createElement('div');
  card.id = 'effectReferenceCard';
  card.className = 'effect-reference-card';

  if (effectDescriptionElement && effectDescriptionElement.parentNode) {
    effectDescriptionElement.insertAdjacentElement('afterend', card);
  } else {
    sidePanelElement.appendChild(card);
  }
}

// Экранирует текст перед вставкой в innerHTML, чтобы строки справки не ломали разметку.
function escapeHtml(value) {
  return String(value)
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#039;');
}

// Меняет содержимое справки при выборе нового эффекта.
function updateEffectReferenceCard(effectId) {
  const card = document.getElementById('effectReferenceCard');

  if (!card) {
    return;
  }

  const info = effectReferenceInfo[effectId];

  if (!info) {
    card.classList.add('hidden');
    card.innerHTML = '';
    return;
  }

  const sectionsHtml = info.sections
    .map((section) => `
      <div class="effect-reference-card__section">
        <div class="effect-reference-card__section-title">${escapeHtml(section.title)}</div>
        <div class="effect-reference-card__section-text">${escapeHtml(section.text)}</div>
      </div>
    `)
    .join('');

  card.classList.remove('hidden');
  card.innerHTML = `
    <div class="effect-reference-card__title">Справка по эффекту</div>
    ${sectionsHtml}
  `;
}

injectOptimizationUiStyles();
createOptimizationInfoCard();
createEffectReferenceCard();

// подпись для режима смешивания в правой панели.
function getBlendLabel(mode) {
  if (mode === 'additive') {
    return 'additive — свет/искры';
  }

  return 'alpha — дым/пар';
}

// Tooltip для режима: при наведении можно объяснить gl.blendFunc(...).
function getBlendTitle(mode) {
  if (mode === 'additive') {
    return 'Additive: gl.blendFunc(gl.SRC_ALPHA, gl.ONE). Цвет новой частицы прибавляется к уже нарисованному цвету. Подходит для светящихся эффектов: искры, фейерверк, туманность.';
  }

  return 'Alpha: gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA). Новая частица смешивается с фоном по прозрачности. Подходит для дыма, пара и снега.';
}


/* =========================================================
   3. POINT PARTICLE SHADER
   ========================================================= */

// Общий vertex shader для эффектов 1–6: одна частица = одна вершина GL_POINTS.
const particleVertexShaderSource = `#version 300 es

/*
  ВЕРШИННЫЙ ШЕЙДЕР ОБЫЧНЫХ ЧАСТИЦ (эффекты 1–6).

  В WebGL каждая частица здесь рисуется как GL_POINTS, то есть как одна вершина.
  GPU превращает эту вершину в квадратный point-sprite, размер которого задаётся через gl_PointSize.
  Это соответствует лекции: для искр, снега, звёзд и похожих эффектов достаточно одной точки,
  потому что такой спрайт всегда развёрнут к наблюдателю.
*/

// Входные данные vertex shader.
// in означает: значение приходит В шейдер из JavaScript/WebGL-буфера.
in vec2 aPosition;    // позиция частицы на экране: x, y
in vec4 aColor;       // цвет частицы: r, g, b, alpha
in float aSize;       // размер частицы в пикселях
in float aShape;      // код формы частицы: искра, дым, снег, пар и т.д.
in float aRotation;   // угол поворота формы частицы

// Выходные данные vertex shader.
// out означает: значение передаётся ИЗ vertex shader во fragment shader.
out vec4 vColor;       // передаём цвет дальше во fragment shader
out float vShape;      // передаём код формы дальше
out float vRotation;   // передаём поворот дальше

void main() {
  // aPosition уже хранится в clip-space: x и y находятся примерно в диапазоне [-1; 1].
  // X: -1=лево, 0=центр, 1=право | Y: -1=низ, 0=центр, 1=верх
  // Поэтому матрицы модели/вида/проекции в этой лабораторной не нужны.
  gl_Position = vec4(aPosition, 0.0, 1.0);

  // gl_PointSize задаёт размер point-sprite в пикселях.
  // Чем больше aSize, тем крупнее искра, снежинка, клуб дыма или частица пара.
  gl_PointSize = aSize;

  // Передаём параметры во фрагментный шейдер без изменения.
  // Там по vShape выбирается форма частицы, а по vColor — цвет и прозрачность.
  vColor = aColor;
  vShape = aShape;
  vRotation = aRotation;
}
`;

// Общий fragment shader для эффектов 1–6: из квадратной точки делает нужную форму.
const particleFragmentShaderSource = `#version 300 es

/*
  ФРАГМЕНТНЫЙ ШЕЙДЕР ОБЫЧНЫХ ЧАСТИЦ.

  Он работает внутри квадрата, созданного из GL_POINTS.
  gl_PointCoord даёт координаты пикселя внутри этого квадрата от (0,0) до (1,1).
  Мы переводим их в диапазон [-1; 1], процедурно строим форму частицы и отбрасываем
  пиксели с почти нулевой прозрачностью через discard.

  Здесь нет отдельных PNG-текстур: формы искры, дыма, снега, пара, фейерверка и туманности
  создаются математически.
*/

precision highp float;

in vec4 vColor;
in float vShape;
in float vRotation;

out vec4 fragColor;

// Простой псевдошум (даёт псевдослучайное число от 0 до 1): 
// нужен дыму, пару и туманности, чтобы частицы не выглядели одинаковыми.
float hash(vec2 p) {
  p = fract(p * vec2(123.34, 456.21));
  p += dot(p, p + 45.32);
  return fract(p.x * p.y);  // Возвращаем псевдослучайное значение в диапазоне [0; 1].
}


// Поворот локальной точки вокруг центра спрайта. 
// Используется для лучей искр, снежинок и фейерверка.
vec2 rotatePoint(vec2 p, float angle) {
  float c = cos(angle);
  float s = sin(angle);

  return vec2(  // Возвращаем новую координату после поворота.
    p.x * c - p.y * s,
    p.x * s + p.y * c
  );
}


// Мягкий круг с плавным краем. 
// Основа для дыма, пара, свечения и ядер частиц.
float softCircle(vec2 p, float radius, float softness) {
  float d = length(p);  // расстояние от текущего пикселя до центра частицы.
  return smoothstep(radius, radius - softness, d);
}


// Тонкая линия внутри частицы.
// Используется для лучей искры, снежинки и фейерверка.
float lineShape(vec2 p, float width, float lengthValue) {
  return
    // abs(p.y) отвечает за толщину линии.
    // Чем меньше width, тем линия тоньше.
    // abs(p.x) отвечает за длину линии.
    // Чем больше lengthValue, тем луч длиннее.
    smoothstep(width, 0.0, abs(p.y)) *
    smoothstep(lengthValue, lengthValue - 0.12, abs(p.x));
}


// Форма искры бенгальского огня: яркое ядро + несколько тонких лучей.
// Частица не является текстурой: форма строится математически в fragment shader.
float starShape(vec2 p) {
  float core = softCircle(p, 0.28, 0.28);  // Яркое мягкое ядро в центре искры.

  // Основные лучи: горизонтальный и вертикальный.
  float ray1 = lineShape(p, 0.035, 1.0);  
  float ray2 = lineShape(vec2(p.y, p.x), 0.035, 1.0); 

  // Диагональные направления под углом примерно 45 градусов.
  vec2 d1 = rotatePoint(p, 0.785398);
  vec2 d2 = rotatePoint(p, -0.785398);

  // Два диагональных луча.
  float ray3 = lineShape(d1, 0.025, 0.85);
  float ray4 = lineShape(d2, 0.025, 0.85);

  // max выбирает самый яркий вклад: либо ядро, либо один из лучей.
  return max(core, max(max(ray1, ray2), max(ray3, ray4)) * 0.9);
}


// Форма снежинки: маленькое ядро + лучи в нескольких направлениях.
float snowShape(vec2 p) {
  float core = softCircle(p, 0.24, 0.2);  // Центральная точка снежинки.

  // Основные лучи: горизонтальный и вертикальный.
  float rayA = lineShape(p, 0.03, 0.75);
  float rayB = lineShape(vec2(p.y, p.x), 0.03, 0.75);

  // Дополнительные лучи под углом примерно 60 градусов.
  vec2 r1 = rotatePoint(p, 1.0472);
  vec2 r2 = rotatePoint(p, -1.0472);

  float rayC = lineShape(r1, 0.025, 0.7);
  float rayD = lineShape(r2, 0.025, 0.7);

  // Объединяем ядро и лучи в одну маску прозрачности.
  return max(core, max(max(rayA, rayB), max(rayC, rayD)));
}


// Форма дыма: большое мягкое пятно с шумом и неровной прозрачностью.
float smokeShape(vec2 p) {
  // Немного растягиваем форму по x и сжимаем по y,
  // чтобы клуб дыма был не идеально круглым.
  p.x *= 1.15;
  p.y *= 0.82;

  float d = length(p);  // Расстояние от центра частицы.

  // Несколько шумов разной "крупности".
  // floor разбивает частицу на маленькие области,
  // а hash даёт каждой области случайную яркость.
  float n1 = hash(floor((p + 1.0) * 7.0));
  float n2 = hash(floor((p + 1.0) * 15.0));
  float n3 = hash(floor((p + 1.0) * 28.0));

  // Смешиваем крупный, средний и мелкий шум.
  float noise = n1 * 0.45 + n2 * 0.35 + n3 * 0.2;  

  // Базовая мягкая прозрачность: центр плотнее, края прозрачнее.
  float alpha = smoothstep(1.05, 0.15, d);

  // Шум делает прозрачность неровной,
  // поэтому дым выглядит как клуб, а не как ровный круг.
  alpha *= 0.6 + noise * 0.55;

  return alpha;
}


// Форма пара.
// Пар похож на дым, но светлее, мягче и более вертикальный.
float steamShape(vec2 p) {
  /*
    Пар:
    - мягкий клуб;
    - полупрозрачный;
    - без резких границ;
    - слегка вытянут вверх;
    - внутри шум, чтобы частицы не выглядели одинаковыми.
  */

  p.y *= 1.18;  // Вытягиваем частицу по вертикали.
  p.x *= 0.82;   // Сужаем по горизонтали, чтобы пар был похож на струю.

  float d = length(p);  // Расстояние до центра.

  // Два слоя шума: крупный и мелкий.
  float n1 = hash(floor((p + 1.0) * 6.0));
  float n2 = hash(floor((p + 1.0) * 13.0));
  float noise = n1 * 0.55 + n2 * 0.45;

  // Основная мягкая форма.
  float soft = smoothstep(1.05, 0.05, d);

  // Дополнительное слабое уплотнение в центре.
  float center = smoothstep(0.46, 0.0, d);

  // Итоговая прозрачность: мягкий край + слабый центр + шум.
  float alpha = soft * (0.42 + noise * 0.28) + center * 0.18;

  return alpha;
}


// Форма частицы фейерверка: короткая вспышка с лучами.
// ядро + несколько лучей.
float fireworkShape(vec2 p) {
  float core = softCircle(p, 0.24, 0.22);  // Горячее ядро вспышки.

  // Основные лучи.
  float ray1 = lineShape(p, 0.025, 0.85);
  float ray2 = lineShape(vec2(p.y, p.x), 0.025, 0.85);

  // Диагональные направления.
  vec2 d1 = rotatePoint(p, 0.785398);
  vec2 d2 = rotatePoint(p, -0.785398);

  float ray3 = lineShape(d1, 0.02, 0.7);
  float ray4 = lineShape(d2, 0.02, 0.7);

  // Возвращаем максимальную яркость ядра или лучей.
  return max(core, max(max(ray1, ray2), max(ray3, ray4)) * 0.9);
}


// Форма частицы туманности: мягкое облако, кольца и спиральный рисунок.
float nebulaShape(vec2 p) {
  float d = length(p);  // Расстояние от центра частицы.

  // Кольца: abs(d - radius) даёт расстояние до окружности нужного радиуса.
  float ring1 = smoothstep(0.12, 0.0, abs(d - 0.62));
  float ring2 = smoothstep(0.09, 0.0, abs(d - 0.36));

  // Светящееся ядро.
  float core = softCircle(p, 0.22, 0.25);

  // Спиральный узор:
  // atan даёт угол точки, d — расстояние от центра.
  // sin создаёт волнистую спиральную деформацию.
  float spiral = sin(atan(p.y, p.x) * 4.0 + d * 12.0) * 0.18;

  // Мягкое облако с учётом спирального смещения.
  float cloud = smoothstep(0.98, 0.08, d + spiral);

  // Складываем кольца, ядро и облако.
  return max(max(ring1, ring2 * 0.65), core * 0.75) + cloud * 0.25;
}


// Форма раскалённой точки/уголька: плотное горячее ядро и мягкое свечение.
float emberShape(vec2 p) {
  float d = length(p);  // Расстояние от центра.
  float core = smoothstep(0.55, 0.0, d);  // Внешнее мягкое свечение.
  float hot = smoothstep(0.18, 0.0, d);  // Очень яркий маленький центр.
  return max(core * 0.75, hot);  // Берём максимум: либо мягкое свечение, либо горячее ядро.
}


void main() {
  // gl_PointCoord — координаты текущего пикселя внутри квадратной точки.
  // После преобразования центр частицы становится (0,0), края — около -1 и 1.
  vec2 p = gl_PointCoord * 2.0 - 1.0;

  // Поворачиваем локальные координаты частицы.
  // Благодаря этому искры, снежинки и вспышки могут иметь разный угол.
  p = rotatePoint(p, vRotation);

  float alpha = 0.0;  // итоговая прозрачность текущего пикселя частицы.

  // vShape — код формы частицы.
  // p.shape записывается в GPU-буфер.
  // Благодаря vShape один fragment shader рисует все типы частиц:
  // искру, дым, снег, фейерверк, пар, туманность и уголёк.
  if (vShape < 0.5) {           // shape 0 — искра бенгальского огня.
    alpha = starShape(p);
  } else if (vShape < 1.5) {    // shape 1 — дым.
    alpha = smokeShape(p);
  } else if (vShape < 3.5) {    // shape 2/3 — снежинка.
    alpha = snowShape(p);
  } else if (vShape < 4.5) {    // shape 4 — частица фейерверка.
    alpha = fireworkShape(p);
  } else if (vShape < 5.5) {    // shape 5 — пар.
    alpha = steamShape(p);
  } else if (vShape < 6.5) {    // shape 6 — туманность.
    alpha = nebulaShape(p);
  } else {                      // всё остальное — раскалённая точка/уголёк.
    alpha = emberShape(p);
  }

  // Умножаем форму частицы на общую прозрачность из JavaScript.
  // Форма даёт локальную прозрачность пикселя,
  alpha *= vColor.a;    // vColor.a задаёт прозрачность всей частицы во время её жизни.

  // Почти прозрачные пиксели не рисуем. Это убирает квадратную рамку point-sprite.
  if (alpha < 0.01) {
    discard;
  }

  fragColor = vec4(vColor.rgb, alpha);
}
`;



/* =========================================================
   3.1. SPARKLER TRAIL SHADER
   ========================================================= */

const sparklerTrailVertexShaderSource = `#version 300 es

/*
  ОТДЕЛЬНЫЙ ШЕЙДЕР ДЛЯ СЛЕДОВ БЕНГАЛЬСКОГО ОГНЯ.

  Основные искры рисуются как GL_POINTS.
  Следы искр рисуются отдельно как GL_LINES.

  Почему отдельно:
  - GL_POINTS рисует саму яркую искру;
  - GL_LINES рисует тонкий хвост за искрой;
  - так проще сделать красивый след, не меняя форму самой искры.

  Этот shader получает уже готовые точки линии:
  начало следа и конец следа.
*/

in vec2 aPosition;  // координата вершины линии следа в clip-space [-1; 1]
in vec4 aColor;

out vec4 vColor;  // передаём цвет во fragment shader

void main() {
  // итоговая позиция вершины линии на экране.
  // aPosition уже готова для экрана, поэтому матрицы камеры/проекции не нужны.
  gl_Position = vec4(aPosition, 0.0, 1.0);

  // Передаём цвет во fragment shader.
  // У разных концов линии alpha разная:
  // ближе к искре след ярче, дальше от искры след прозрачнее.
  vColor = aColor;
}
`;


const sparklerTrailFragmentShaderSource = `#version 300 es

precision highp float;

in vec4 vColor;   // цвет, пришедший из vertex shader

out vec4 fragColor;  // итоговый цвет пикселя линии

void main() {
  // Для следа ничего процедурно не считаем.
  // Просто красим каждый пиксель линии в переданный цвет.
  fragColor = vColor;
}
`;

/* =========================================================
   4. OPTIMIZATION SHADERS
   ========================================================= */

const beforeSingleVertexShaderSource = `#version 300 es

/*
  ШЕЙДЕР ДЛЯ РЕЖИМА ДО ОПТИМИЗАЦИИ.

  Здесь одна частица — это не GL_POINTS, а квадрат из 4 вершин.
  Квадрат рисуется как TRIANGLE_STRIP.

  Главное:
  - геометрия квадрата одна и та же;
  - но каждая частица вызывается отдельно через gl.drawArrays;
  - позиция, цвет, размер и поворот передаются через uniform;
  - при 5000 частицах получается 5000 draw calls.

  Это медленнее, потому что CPU 5000 раз отдаёт команду GPU на отрисовку
*/

// Угол квадрата.
// У квадрата 4 вершины: (-1,-1), (1,-1), (-1,1), (1,1).
// Это локальные координаты угла относительно центра частицы.
in vec2 aQuadCorner;

// uniform — данные, одинаковые для текущего draw call.
// В режиме ДО каждый draw call рисует одну частицу,
// поэтому перед каждым drawArrays эти uniform обновляются из JavaScript.
uniform vec2 uPosition;    // центр текущей частицы на экране
uniform vec4 uColor;       // цвет текущей частицы
uniform float uSize;       // размер текущей частицы в пикселях
uniform float uRotation;   // поворот текущей частицы
uniform vec2 uPixelToClip; // перевод пикселей в координаты clip-space

out vec2 vLocalCoord;
out vec4 vColor;

void main() {
  // нужны для поворота угла квадрата.
  float c = cos(uRotation);
  float s = sin(uRotation);

  // Поворачиваем угол квадрата вокруг центра частицы.
  vec2 rotatedCorner = vec2(
    aQuadCorner.x * c - aQuadCorner.y * s,
    aQuadCorner.x * s + aQuadCorner.y * c
  );

  // Размер частицы задаётся в пикселях,
  // затем переводится в clip-space через uPixelToClip.
  vec2 offset = rotatedCorner * uSize * uPixelToClip;

  gl_Position = vec4(uPosition + offset, 0.0, 1.0);

  vLocalCoord = aQuadCorner;
  vColor = uColor;
}
`;

const beforeSingleFragmentShaderSource = `#version 300 es

precision highp float;

in vec2 vLocalCoord;  // Локальная координата пикселя внутри квадрата частицы.
in vec4 vColor;

out vec4 fragColor;

void main() {
  // Расстояние от текущего пикселя до центра частицы.
  // Чем меньше d, тем пиксель ближе к центру.
  float d = length(vLocalCoord);

  // Яркое плотное ядро частицы.
  // smoothstep даёт плавное затухание от центра к краю.
  float core = smoothstep(0.45, 0.0, d);

  // Более широкое мягкое свечение вокруг ядра.
  float glow = smoothstep(1.0, 0.08, d);

  float alpha = (glow * 0.55 + core * 0.75) * vColor.a;

  // Почти прозрачные пиксели не рисуем. Это убирает квадратную рамку point-sprite.
  if (alpha < 0.01) {
    discard;
  }

  fragColor = vec4(vColor.rgb, alpha);  // Финальный цвет пикселя.
}
`;


// Shader режима ПОСЛЕ оптимизации.
// Здесь 5000 частиц рисуются одним вызовом drawArraysInstanced.

const instancedVertexShaderSource = `#version 300 es

/*
ШЕЙДЕР ДЛЯ РЕЖИМА ПОСЛЕ ОПТИМИЗАЦИИ: INSTANCING.

  Идея instancing:
  - есть одна общая геометрия квадрата;
  - она повторяется много раз;
  - для каждой копии берутся свои position/color/size/rotation;
  - вся система из 5000 частиц рисуется одним drawArraysInstanced.

  В JavaScript для instance-атрибутов стоит:
  gl.vertexAttribDivisor(..., 1)

  Это значит:
  - aQuadCorner меняется на каждую вершину квадрата;
  - aInstancePosition, aInstanceColor, aInstanceSize, aInstanceRotation
    меняются один раз на каждую частицу-экземпляр.
*/

// Общая геометрия квадрата.
// Одна и та же для всех 5000 частиц.
in vec2 aQuadCorner;

// Данные конкретной частицы-экземпляра.
// Эти значения WebGL берёт из instance-буферов.
in vec2 aInstancePosition;     // центр конкретной частицы
in vec4 aInstanceColor;        // цвет конкретной частицы
in float aInstanceSize;        // размер конкретной частицы
in float aInstanceRotation;    // поворот конкретной частицы

uniform vec2 uPixelToClip;  // Перевод размера из пикселей в clip-space.

out vec2 vLocalCoord;
out vec4 vColor;

void main() {
  float c = cos(aInstanceRotation);
  float s = sin(aInstanceRotation);

  // Поворачиваем угол квадрата.
  vec2 rotatedCorner = vec2(
    aQuadCorner.x * c - aQuadCorner.y * s,
    aQuadCorner.x * s + aQuadCorner.y * c
  );

  // Размер частицы задаётся в пикселях,
  // затем переводится в clip-space через uPixelToClip.
  vec2 offset = rotatedCorner * aInstanceSize * uPixelToClip;

  // Итоговая позиция = центр конкретной частицы + смещение угла квадрата.
  // Главное отличие от режима ДО:
  // здесь WebGL сам повторяет эту операцию для всех 5000 экземпляров.
  gl_Position = vec4(aInstancePosition + offset, 0.0, 1.0);

  vLocalCoord = aQuadCorner;
  vColor = aInstanceColor;
}
`;

const instancedFragmentShaderSource = `#version 300 es

precision highp float;

in vec2 vLocalCoord;
in vec4 vColor;

out vec4 fragColor;

void main() {
  float d = length(vLocalCoord);

  float core = smoothstep(0.45, 0.0, d);  // Яркое ядро.
  float glow = smoothstep(1.0, 0.08, d);  // Мягкое внешнее свечение.

  // Итоговая прозрачность частицы.
  float alpha = (glow * 0.55 + core * 0.75) * vColor.a;

  // Почти прозрачные пиксели не рисуем. Это убирает квадратную рамку point-sprite.
  if (alpha < 0.01) {
    discard;
  }

  fragColor = vec4(vColor.rgb, alpha);  // Финальный цвет.
}
`;


/* =========================================================
   5. SHADER UTILS
   ========================================================= */

// Компилирует один GLSL-шейдер и сразу показывает ошибку, если в shader source есть синтаксическая проблема.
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

// Связывает vertex + fragment shader в одну WebGL-программу для конкретного способа рендера.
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

// Программа для обычных point-частиц эффектов 1–6.
// Её используют: бенгальский огонь, дым, снег, пар, фейерверк, туманность.
const particleProgram = createProgram(
  particleVertexShaderSource,
  particleFragmentShaderSource
);

// Программа для линий-хвостов бенгальского огня.
// Она рисует не сами искры, а их следы через GL_LINES.
const sparklerTrailProgram = createProgram(
  sparklerTrailVertexShaderSource,
  sparklerTrailFragmentShaderSource
);

// Программа для медленного режима ДО: 5000 отдельных drawArrays.
const beforeSingleProgram = createProgram(
  beforeSingleVertexShaderSource,
  beforeSingleFragmentShaderSource
);

// Программа для быстрого режима ПОСЛЕ: один drawArraysInstanced.
const instancedProgram = createProgram(
  instancedVertexShaderSource,
  instancedFragmentShaderSource
);

/* -------------------------
   Locations: адреса переменных shader
   ------------------------- */

// Location — это адрес переменной внутри GPU-программы.
// JavaScript не может обратиться к shader-переменной напрямую по имени каждый кадр.
// Поэтому один раз получаем location, а потом используем его при передаче данных.

// Attribute — входные данные vertex shader.
// Они обычно приходят из буферов: позиция, цвет, размер, форма, поворот.

// Uniform — общее значение для draw call.
// Например: позиция одной частицы, размер, цвет или pixelToClip.


// Attribute locations для общей программы point-частиц.
// Эти адреса нужны, чтобы связать JavaScript-буферы с in-переменными shader.
const locations = {
  // aPosition — позиция частицы на экране.
  position: gl.getAttribLocation(particleProgram, 'aPosition'),

  // aColor — цвет и прозрачность частицы.
  color: gl.getAttribLocation(particleProgram, 'aColor'),

  // aSize — размер point-sprite в пикселях.
  size: gl.getAttribLocation(particleProgram, 'aSize'),

  // aShape — код формы: искра, дым, снег, пар и т.д.
  shape: gl.getAttribLocation(particleProgram, 'aShape'),

  // aRotation — угол поворота формы внутри частицы.
  rotation: gl.getAttribLocation(particleProgram, 'aRotation'),
};


// Locations для shader следов бенгальского огня.
// Следы рисуются линиями, поэтому нужны только координата вершины линии и её цвет.
const sparklerTrailLocations = {
  position: gl.getAttribLocation(sparklerTrailProgram, 'aPosition'),
  color: gl.getAttribLocation(sparklerTrailProgram, 'aColor'),
};


// Uniform/attribute locations для режима ДО оптимизации.
const beforeSingleLocations = {
  quadCorner: gl.getAttribLocation(beforeSingleProgram, 'aQuadCorner'),

  position: gl.getUniformLocation(beforeSingleProgram, 'uPosition'),
  color: gl.getUniformLocation(beforeSingleProgram, 'uColor'),
  size: gl.getUniformLocation(beforeSingleProgram, 'uSize'),
  rotation: gl.getUniformLocation(beforeSingleProgram, 'uRotation'),
  pixelToClip: gl.getUniformLocation(beforeSingleProgram, 'uPixelToClip'),
};


// Locations для instancing: общий квадрат + данные отдельной частицы.
const instancedLocations = {
  quadCorner: gl.getAttribLocation(instancedProgram, 'aQuadCorner'),
  instancePosition: gl.getAttribLocation(instancedProgram, 'aInstancePosition'),
  instanceColor: gl.getAttribLocation(instancedProgram, 'aInstanceColor'),
  instanceSize: gl.getAttribLocation(instancedProgram, 'aInstanceSize'),
  instanceRotation: gl.getAttribLocation(instancedProgram, 'aInstanceRotation'),
  pixelToClip: gl.getUniformLocation(instancedProgram, 'uPixelToClip'),
};


/* =========================================================
   6. POINT PARTICLE BUFFERS
   ========================================================= */

/*
  Максимальное количество обычных point-частиц.

  Где менять:
  - если нужно больше частиц в эффектах 1–6, увеличь MAX_PARTICLES;
  - если компьютер начинает тормозить, уменьши это значение;
  - оптимизационный тест на 5000 частиц задаётся отдельно через OPT_COUNT.
*/
// Верхний предел обычного пула частиц: массив заранее выделен, чтобы не создавать объекты каждый кадр.
const MAX_PARTICLES = 6500;

// Количество частиц в обычных эффектах.
// Эти константы защищают массив particles от случайного выхода за пределы MAX_PARTICLES.
// Количество активных частиц в эффектах 1–6.
const SPARKLER_SPARK_COUNT = 1050;
const SMOKE_PARTICLE_COUNT = 980;
const SNOW_PARTICLE_COUNT = 1650;
const STEAM_PARTICLE_COUNT = 1450;
const NEBULA_PARTICLE_COUNT = 1800;

// Длина истории для отдельных светящихся следов бенгальского огня.
// 7 шагов дают заметный хвост, но не перегружают видеокарту.
const SPARKLER_TRAIL_STEPS = 7;

// Защита от ошибки: нельзя создать эффектов больше, чем размер общего пула particles.
function assertParticleCapacity(count, effectName) {
  if (count > MAX_PARTICLES) {
    throw new Error(
      `${effectName}: нужно ${count} частиц, но MAX_PARTICLES = ${MAX_PARTICLES}. Увеличь MAX_PARTICLES.`
    );
  }
}

assertParticleCapacity(SPARKLER_SPARK_COUNT, 'Бенгальский огонь');
assertParticleCapacity(SMOKE_PARTICLE_COUNT, 'Дым');
assertParticleCapacity(SNOW_PARTICLE_COUNT, 'Снег');
assertParticleCapacity(STEAM_PARTICLE_COUNT, 'Пар');
assertParticleCapacity(NEBULA_PARTICLE_COUNT, 'Туманность');


// TypedArray для передачи данных на GPU: быстрее обычных JS-массивов и подходит для bufferData.
const positionData = new Float32Array(MAX_PARTICLES * 2);
const colorData = new Float32Array(MAX_PARTICLES * 4);
const sizeData = new Float32Array(MAX_PARTICLES);
const shapeData = new Float32Array(MAX_PARTICLES);
const rotationData = new Float32Array(MAX_PARTICLES);

// Создаёт WebGL-буфер и связывает его с attribute в текущем VAO.
function createDynamicBuffer(attributeLocation, size) {
  const buffer = gl.createBuffer();

  gl.bindBuffer(gl.ARRAY_BUFFER, buffer);

  gl.vertexAttribPointer(attributeLocation, size, gl.FLOAT, false, 0, 0);
  gl.enableVertexAttribArray(attributeLocation);

  return buffer;
}

// VAO запоминает, какие буферы подключены к каким attributes для point-частиц.
const vao = gl.createVertexArray();

gl.bindVertexArray(vao);

const positionBuffer = createDynamicBuffer(locations.position, 2);
const colorBuffer = createDynamicBuffer(locations.color, 4);
const sizeBuffer = createDynamicBuffer(locations.size, 1);
const shapeBuffer = createDynamicBuffer(locations.shape, 1);
const rotationBuffer = createDynamicBuffer(locations.rotation, 1);

gl.bindVertexArray(null);




/* =========================================================
   6.1. BUFFERS FOR SPARKLER TRAILS
   ========================================================= */

// История прошлых X-координат искр: нужна для отдельных линий-следов.
const sparklerTrailHistoryX = new Float32Array(
  SPARKLER_SPARK_COUNT * SPARKLER_TRAIL_STEPS
);
const sparklerTrailHistoryY = new Float32Array(
  SPARKLER_SPARK_COUNT * SPARKLER_TRAIL_STEPS
);

// На один сегмент следа нужно две вершины: начало и конец линии.
const sparklerTrailPositionData = new Float32Array(
  SPARKLER_SPARK_COUNT * SPARKLER_TRAIL_STEPS * 2 * 2
);
const sparklerTrailColorData = new Float32Array(
  SPARKLER_SPARK_COUNT * SPARKLER_TRAIL_STEPS * 2 * 4
);

const sparklerTrailVao = gl.createVertexArray();
const sparklerTrailPositionBuffer = gl.createBuffer();
const sparklerTrailColorBuffer = gl.createBuffer();

gl.bindVertexArray(sparklerTrailVao);

gl.bindBuffer(gl.ARRAY_BUFFER, sparklerTrailPositionBuffer);
gl.vertexAttribPointer(sparklerTrailLocations.position, 2, gl.FLOAT, false, 0, 0);
gl.enableVertexAttribArray(sparklerTrailLocations.position);

gl.bindBuffer(gl.ARRAY_BUFFER, sparklerTrailColorBuffer);
gl.vertexAttribPointer(sparklerTrailLocations.color, 4, gl.FLOAT, false, 0, 0);
gl.enableVertexAttribArray(sparklerTrailLocations.color);

gl.bindVertexArray(null);

// Сбрасывает хвост конкретной искры, чтобы после respawn не было линии через весь экран.
function resetSparklerTrailForIndex(index, x, y) {
  const base = index * SPARKLER_TRAIL_STEPS;

  for (let i = 0; i < SPARKLER_TRAIL_STEPS; i++) {
    sparklerTrailHistoryX[base + i] = x;
    sparklerTrailHistoryY[base + i] = y;
  }
}

// Сдвигает историю координат: новая позиция становится первой, старые уходят дальше по хвосту.
function pushSparklerTrailPoint(index, x, y) {
  const base = index * SPARKLER_TRAIL_STEPS;

  for (let i = SPARKLER_TRAIL_STEPS - 1; i > 0; i--) {
    sparklerTrailHistoryX[base + i] = sparklerTrailHistoryX[base + i - 1];
    sparklerTrailHistoryY[base + i] = sparklerTrailHistoryY[base + i - 1];
  }

  sparklerTrailHistoryX[base] = x;
  sparklerTrailHistoryY[base] = y;
}

// Рисует все хвосты бенгальского огня через GL_LINES перед основными GL_POINTS.
function renderSparklerTrails() {
  let vertexCount = 0;

  for (let i = 0; i < SPARKLER_SPARK_COUNT; i++) {
    const p = particles[i];

    if (!p.alive || p.delay > 0 || p.a <= 0.01) {
      continue;
    }

    let fromX = p.x;
    let fromY = p.y;

    for (let step = 0; step < SPARKLER_TRAIL_STEPS; step++) {
      const historyIndex = i * SPARKLER_TRAIL_STEPS + step;
      const toX = sparklerTrailHistoryX[historyIndex];
      const toY = sparklerTrailHistoryY[historyIndex];

      const dx = fromX - toX;
      const dy = fromY - toY;

      // Нулевые сегменты не отправляем в GPU, чтобы массив следов не засорялся.
      if (dx * dx + dy * dy < 0.0000004) {
        fromX = toX;
        fromY = toY;
        continue;
      }

      const fadeStart = 1.0 - step / (SPARKLER_TRAIL_STEPS + 1);
      const fadeEnd = 1.0 - (step + 1) / (SPARKLER_TRAIL_STEPS + 1);

      const alphaStart = p.a * 0.38 * fadeStart;
      const alphaEnd = p.a * 0.38 * fadeEnd;

      const baseVertex = vertexCount;

      sparklerTrailPositionData[baseVertex * 2 + 0] = fromX;
      sparklerTrailPositionData[baseVertex * 2 + 1] = fromY;
      sparklerTrailPositionData[(baseVertex + 1) * 2 + 0] = toX;
      sparklerTrailPositionData[(baseVertex + 1) * 2 + 1] = toY;

      // Горячий конец следа бело-жёлтый, дальний конец постепенно уходит в оранжевый.
      sparklerTrailColorData[baseVertex * 4 + 0] = Math.min(1.0, p.r * 1.15);
      sparklerTrailColorData[baseVertex * 4 + 1] = Math.min(1.0, p.g * 1.08);
      sparklerTrailColorData[baseVertex * 4 + 2] = Math.min(1.0, p.b * 0.8 + 0.08);
      sparklerTrailColorData[baseVertex * 4 + 3] = alphaStart;

      sparklerTrailColorData[(baseVertex + 1) * 4 + 0] = Math.min(1.0, p.r * 0.9);
      sparklerTrailColorData[(baseVertex + 1) * 4 + 1] = Math.min(1.0, p.g * 0.55);
      sparklerTrailColorData[(baseVertex + 1) * 4 + 2] = Math.min(1.0, p.b * 0.35);
      sparklerTrailColorData[(baseVertex + 1) * 4 + 3] = alphaEnd;

      vertexCount += 2;

      fromX = toX;
      fromY = toY;
    }
  }

  if (vertexCount === 0) {
    return;
  }

  gl.useProgram(sparklerTrailProgram);
  gl.bindVertexArray(sparklerTrailVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, sparklerTrailPositionBuffer);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    sparklerTrailPositionData.subarray(0, vertexCount * 2),
    gl.DYNAMIC_DRAW
  );

  gl.bindBuffer(gl.ARRAY_BUFFER, sparklerTrailColorBuffer);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    sparklerTrailColorData.subarray(0, vertexCount * 4),
    gl.DYNAMIC_DRAW
  );

  gl.lineWidth(1);
  gl.drawArrays(gl.LINES, 0, vertexCount);

  gl.bindVertexArray(null);
}


/* =========================================================
   7. UTILS
   ========================================================= */

// Случайное число в диапазоне [min; max): вариативность делает частицы живыми.
function random(min, max) {
  return min + Math.random() * (max - min);
}

// Возвращает -1 или +1: удобно для случайного отклонения влево/вправо.
function randomSign() {
  return Math.random() < 0.5 ? -1 : 1;
}

// Ограничивает значение: не даёт размеру, альфе или времени выйти за допустимые пределы.
function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value));
}

// Линейная интерполяция: плавно меняет размер/значение от a к b.
function lerp(a, b, t) {
  return a + (b - a) * t;
}

// Записывает цвет частицы и запоминает baseAlpha для дальнейшего затухания.
function setColor(p, r, g, b, a) {
  p.r = r;
  p.g = g;
  p.b = b;
  p.a = a;
  p.baseAlpha = a;
}

// Берёт случайный цвет из палитры, используется во фейерверке.
function pickPaletteColor(palette) {
  return palette[Math.floor(Math.random() * palette.length)];
}

// Плавная S-кривая 0..1: удобна для fade-in/fade-out без резких скачков.
function smoothStep01(x) {
  const t = clamp(x, 0, 1);
  return t * t * (3 - 2 * t);
}

// Проверяет, можно ли частицу отправлять на GPU: она жива, видима и имеет корректные числа.
function isRenderableParticle(p) {
  return (
    p.alive &&
    p.delay <= 0 &&
    Number.isFinite(p.x) &&
    Number.isFinite(p.y) &&
    Number.isFinite(p.size) &&
    Number.isFinite(p.a) &&
    p.size > 0.01 &&
    p.a > 0.001
  );
}




/* =========================================================
   8. PARTICLES FOR BASIC EFFECTS
   ========================================================= */

// Фабрика одной CPU-частицы для эффектов 1–6: объект хранит всю физику и внешний вид.
function createParticle() {
  return {
    alive: false, // активна ли частица; false = не рисуем и можно переиспользовать

    x: 0, // позиция по X в clip-space [-1; 1]
    y: 0, // позиция по Y в clip-space [-1; 1]

    vx: 0, // скорость по X: каждый кадр добавляется к позиции
    vy: 0, // скорость по Y: направление вверх/вниз зависит от знака

    ax: 0, // ускорение по X: ветер, торможение, притяжение к траектории
    ay: 0, // ускорение по Y: гравитация, подъём или падение

    life: 0, // оставшееся время жизни частицы
    maxLife: 1, // исходная жизнь: по ней считаем возраст и затухание

    delay: 0, // задержка старта: нужна, чтобы частицы не рождались все в один кадр

    size: 8, // текущий размер в пикселях: передаётся в gl_PointSize
    startSize: 8, // размер в начале жизни
    endSize: 1, // размер в конце жизни

    r: 1, // красный канал цвета
    g: 1, // зелёный канал цвета
    b: 1, // синий канал цвета
    a: 1, // текущая прозрачность
    baseAlpha: 1, // максимальная прозрачность до затухания

    shape: 0, // код формы: fragment shader выбирает star/smoke/snow/firework/...

    rotation: 0, // поворот процедурной формы внутри point-sprite
    rotationSpeed: 0, // угловая скорость вращения

    custom1: 0, // свободный параметр: фаза шума/угол/паттерн
    custom2: 0, // свободный параметр: частота/сила/случайный коэффициент
    custom3: 0, // свободный параметр: амплитуда/вариант движения
    custom4: 0, // свободный параметр: ветер/дополнительный множитель

    streamX: 0, // для пара: X-координата источника конкретной струи

    role: '', // роль частицы во фейерверке: rocket/spark/micro
  };
}

// Общий пул частиц: все эффекты 1–6 переиспользуют одни и те же объекты.
const particles = [];

for (let i = 0; i < MAX_PARTICLES; i++) {
  particles.push(createParticle());
}

// При переключении эффекта выключает старые частицы, чтобы они не смешивались с новым эффектом.
function killAllParticles() {
  for (const p of particles) {
    p.alive = false;
    p.delay = 0;
  }
}

// БАЗОВЫЙ ЗАКОН ЖИЗНИ ЧАСТИЦЫ
// Эта функция вызывается в update() почти всех эффектов.
// Она описывает общий жизненный цикл частицы:
//
// 1) delay — задержка перед появлением;
// 2) скорость меняется под действием ускорения;
// 3) позиция меняется по скорости;
// 4) поворот меняется по угловой скорости;
// 5) life уменьшается;
// 6) размер и прозрачность зависят от оставшейся жизни;
// 7) если life <= 0, частица считается умершей.
function updateBasicParticle(p, dt) {
  // delay — время ожидания перед стартом частицы.
  // Пока delay > 0, частица ещё не двигается и не обновляет жизнь.
  if (p.delay > 0) {
    p.delay -= dt;
    return;
  }

  // УСКОРЕНИЕ → СКОРОСТЬ.
  // vx/vy — скорость частицы по x/y.
  // ax/ay — ускорение, то есть сила/воздействие: гравитация, ветер, торможение.
  p.vx += p.ax * dt;
  p.vy += p.ay * dt;

  // СКОРОСТЬ → ПОЗИЦИЯ.
  // Чем больше vx/vy, тем быстрее частица смещается по экрану.
  // dt нужен, чтобы движение не зависело от FPS.
  p.x += p.vx * dt;
  p.y += p.vy * dt;

  // Вращение частицы.
  // rotation — текущий угол, rotationSpeed — скорость вращения.
  p.rotation += p.rotationSpeed * dt;

  // Уменьшаем оставшееся время жизни.
  // maxLife — полная жизнь частицы, life — сколько осталось.
  p.life -= dt;

  // t показывает, какая доля жизни осталась:
  // t = 1 — частица только родилась;
  // t = 0 — частица умерла.
  const t = clamp(p.life / p.maxLife, 0, 1);

  // Размер плавно меняется от startSize к endSize.
  // При t=1 размер около startSize, при t=0 около endSize.
  p.size = lerp(p.endSize, p.startSize, t);

  // Прозрачность уменьшается вместе с жизнью.
  // baseAlpha — максимальная прозрачность частицы.
  p.a = p.baseAlpha * t;

  // Если жизнь закончилась — частица больше неактивна.
  // Потом конкретный эффект может пересоздать её через spawn().
  if (p.life <= 0) {
    p.alive = false;
  }
}



/* =========================================================
   9. EFFECT 1: SPARKLER
   ========================================================= */

// Эффект 1: бенгальский огонь. Точечный эмиттер, радиальные искры, additive, отдельные следы.

// ХАРАКТЕРИСТИКИ ИСКРЫ БЕНГАЛЬСКОГО ОГНЯ:
//
// Эмиттер: точка около центра экрана.
// Направление: задаётся случайным angle от 0 до 2π.
// Скорость: speed случайная, поэтому искры летят на разную дальность.
// Жизнь: короткая, 0.22–1.12 секунды.
// Размер: от крупной яркой точки к маленькой.
// Цвет: бело-жёлтый, оранжевый или красноватый.
// Форма: starShape или emberShape.
// Дополнительно: у каждой искры есть след из прошлых координат.

// spawn() — это рождение частицы.
// Здесь задаются её стартовые характеристики:
//
// alive      — активна ли частица;
// delay      — задержка перед началом движения;
// x, y       — стартовая позиция;
// vx, vy     — начальная скорость;
// ax, ay     — ускорение/силы;
// maxLife    — полная продолжительность жизни;
// life       — текущее оставшееся время;
// startSize  — размер при рождении;
// endSize    — размер к концу жизни;
// r, g, b, a — цвет и прозрачность;
// shape      — форма во fragment shader;
// rotation   — начальный угол;
// rotationSpeed — скорость вращения;
// custom1..4 — дополнительные параметры конкретного эффекта.


const sparklerEffect = {
  id: 'sparkler',
  name: 'Бенгальский огонь',
  description:
    'Искры рождаются из центра, разлетаются в хаотичные стороны, имеют разные скорости, яркость, жизнь и размер.',
  blend: 'additive',
  clearColor: [0.0, 0.0, 0.0, 1.0],

  // init вызывается при включении эффекта. Он очищает старые частицы и создаёт стартовый набор искр.
  init() {
    killAllParticles();

    // Цикл заполняет первые SPARKLER_SPARK_COUNT элементов общего пула particles.
    for (let i = 0; i < SPARKLER_SPARK_COUNT; i++) {
      this.spawn(particles[i], true, i);
    }
  },

  // spawn задаёт одной искре начальные параметры: направление, скорость, цвет, размер и жизнь.
  spawn(p, scatter = false, trailIndex = -1) {
    // Угол 0..2π задаёт радиальное направление разлёта от центра.
    const angle = random(0, Math.PI * 2);

    // Скорость случайная: поэтому искры летят на разные расстояния и выглядят естественно.
    const speed = random(0.45, 1.85);
    
    // scatter нужен при первом запуске: часть искр уже находится не строго в центре.
    const startOffset = scatter ? random(0.0, 0.85) : random(0.0, 0.12);

    p.alive = true;  // активна ли частица;
    p.delay = scatter ? random(0.0, 1.2) : random(0.0, 0.08);  // задержка перед началом движения;

    // стартовая позиция;
    p.x = Math.cos(angle) * startOffset * random(0.08, 0.35);
    p.y = Math.sin(angle) * startOffset * random(0.08, 0.35);

    // начальная скорость;
    p.vx = Math.cos(angle) * speed * random(0.55, 1.25) + random(-0.22, 0.22);
    p.vy = Math.sin(angle) * speed * random(0.55, 1.25) + random(-0.22, 0.22);

    // ускорение/силы;
    p.ax = -p.vx * random(0.35, 0.85) + random(-0.15, 0.15);
    p.ay = -0.45 - p.vy * random(0.05, 0.35) + random(-0.08, 0.08);

    p.maxLife = random(0.22, 1.12);  // полная продолжительность жизни;
    p.life = p.maxLife * random(0.35, 1.0);  // текущее оставшееся время;

    p.startSize = random(8, 32);  // размер при рождении;
    p.endSize = random(1, 4);  // размер к концу жизни;
    p.size = p.startSize;

    const brightness = random(0.6, 1.25);
    const hot = Math.random();

    if (hot > 0.74) {
      setColor(
        p,
        1.0 * brightness,
        1.0 * brightness,
        0.88 * brightness,
        random(0.75, 1.0)
      );
    } else if (hot > 0.34) {
      setColor(
        p,
        1.0 * brightness,
        0.72 * brightness,
        0.18 * brightness,
        random(0.55, 0.95)
      );
    } else {
      setColor(
        p,
        1.0 * brightness,
        0.36 * brightness,
        0.04 * brightness,
        random(0.45, 0.85)
      );
    }

    p.shape = Math.random() < 0.72 ? 0 : 7;
    p.rotation = angle;
    p.rotationSpeed = random(-10.0, 10.0);
    p.custom1 = random(0, Math.PI * 2);

    if (trailIndex >= 0) {
      resetSparklerTrailForIndex(trailIndex, p.x, p.y);
    }
  },

  // update вызывается каждый кадр из render(). Закон: след -> турбулентность -> базовая физика -> respawn.
  update(dt, time) {
    // Обходим только диапазон искр, а не весь общий пул MAX_PARTICLES.
    for (let i = 0; i < SPARKLER_SPARK_COUNT; i++) {
      const p = particles[i];

      if (!p.alive) {
        this.spawn(p, false, i);
      }

      if (p.delay > 0) {
        p.delay -= dt;
        continue;
      }

      // Перед перемещением запоминаем старую позицию: по ней строится отдельный след искры.
      pushSparklerTrailPoint(i, p.x, p.y);

      p.vx += Math.sin(time * 7.0 + p.custom1) * 0.08 * dt;
      p.vy += Math.cos(time * 6.0 + p.custom1) * 0.08 * dt;

      updateBasicParticle(p, dt);

      if (!p.alive || Math.abs(p.x) > 1.25 || Math.abs(p.y) > 1.25) {
        this.spawn(p, false, i);
      }
    }
  },
};

/* =========================================================
   10. EFFECT 2: SMOKE
   ========================================================= */

// Эффект 2: дым. Нижний эмиттер, мягкие клубы, рост размера, alpha blending.

// ХАРАКТЕРИСТИКИ ЧАСТИЦЫ ДЫМА:
//
// Эмиттер: нижняя область экрана.
// Движение: медленный подъём вверх + боковое закручивание.
// Жизнь: длинная, 4.5–10.5 секунд.
// Размер: сильно растёт от маленького клуба к большому облаку.
// Прозрачность: появляется, становится плотнее в середине жизни, затем исчезает.
// Цвет: тёмно-серый.
// Форма: smokeShape, мягкое пятно с шумом.
// Режим смешивания: alpha, потому что дым не светится.

const smokeEffect = {
  id: 'smoke',
  name: 'Дым',
  description:
    'Дым тяжёлый, тёмный и широкий: клубы рождаются внизу, расползаются по экрану, увеличиваются, медленно закручиваются и растворяются.',
  blend: 'alpha',
  clearColor: [0.028, 0.029, 0.033, 1.0],

  // init дыма: очищает сцену и создаёт облако частиц с разным возрастом.
  init() {
    killAllParticles();

    // Стартовый scatter распределяет дым по высоте, чтобы эффект сразу был заполненным.
    for (let i = 0; i < SMOKE_PARTICLE_COUNT; i++) {
      this.spawn(particles[i], true);
    }
  },

  // spawn дыма: частица рождается снизу, получает серый цвет, медленный подъём и большой конечный размер.
  spawn(p, scatter = false) {
    // startAge нужен при первом заполнении: часть клубов уже выглядит «старше».
    const startAge = scatter ? random(0, 1) : 0;

    p.alive = true;
    p.delay = scatter ? random(0.0, 3.0) : random(0.0, 0.4);

    p.x = random(-0.22, 0.22) + randomSign() * Math.pow(Math.random(), 3.0) * 0.18;
    p.y = -0.92 + startAge * random(0.0, 1.65);

    p.vx = random(-0.12, 0.12);
    p.vy = random(0.05, 0.22);

    p.ax = random(-0.035, 0.035);
    p.ay = random(-0.005, 0.018);

    p.maxLife = random(4.5, 10.5);
    p.life = p.maxLife * (1.0 - startAge * random(0.55, 0.95));

    p.startSize = random(28, 62);
    p.endSize = random(150, 300);
    p.size = p.startSize;

    const shade = random(0.16, 0.44);
    const warm = random(0.0, 0.045);

    setColor(
      p,
      shade + warm,
      shade + warm * 0.5,
      shade + random(0.0, 0.035),
      random(0.08, 0.24)
    );

    p.shape = 1;
    p.rotation = random(0, Math.PI * 2);
    p.rotationSpeed = random(-0.85, 0.85);

    p.custom1 = random(0, Math.PI * 2);
    p.custom2 = random(0.6, 1.8);
    p.custom3 = random(-0.35, 0.35);
  },

  // update дыма: подъём + закручивание + плавное появление/исчезновение по возрасту.
  update(dt, time) {
    for (let i = 0; i < SMOKE_PARTICLE_COUNT; i++) {
      const p = particles[i];

      if (!p.alive) {
        this.spawn(p);
      }

      if (p.delay > 0) {
        p.delay -= dt;
        continue;
      }

      const age = 1.0 - p.life / p.maxLife;

      const swirl =
        Math.sin(time * p.custom2 + p.custom1 + p.y * 5.0) * 0.065 +
        Math.cos(time * 0.7 + p.x * 6.0) * 0.025;

      p.vx += (swirl + p.custom3 * 0.03) * dt;
      p.vy += Math.sin(time * 0.8 + p.custom1) * 0.012 * dt;

      p.vx *= 0.992;
      p.vy *= 0.997;

      updateBasicParticle(p, dt);

      p.a = p.baseAlpha * Math.sin(age * Math.PI) * (0.96 + 0.04 * Math.sin(time * 2.1 + p.custom1));

      if (!p.alive || p.y > 1.24 || Math.abs(p.x) > 1.25) {
        this.spawn(p);
      }
    }
  },
};

/* =========================================================
   11. EFFECT 3: SNOW
   ========================================================= */

// Эффект 3: снег. Верхний линейный эмиттер, падение вниз, боковой ветер, вращение.

// ХАРАКТЕРИСТИКИ СНЕЖИНКИ:
//
// Эмиттер: верхняя широкая линия экрана.
// Движение: вниз под действием vy и слабого ay.
// Ветер: боковое смещение через sin/cos.
// Жизнь: 4–10 секунд.
// Размер: мелкий или крупный, иногда яркий хлопок.
// Прозрачность: почти постоянная, потому что снежинка не должна гаснуть как искра.
// Форма: snowShape.
// Режим смешивания: alpha.

const snowEffect = {
  id: 'snow',
  name: 'Снег',
  description:
    'Сверху рождаются только снежинки: крупный снег, мелкий снег и редкие яркие хлопья. Частицы падают с разной скоростью, дрейфуют и вращаются.',
  blend: 'alpha',
  clearColor: [0.018, 0.035, 0.075, 1.0],

  // init снега: создаёт много снежинок по всему экрану, чтобы снег был виден сразу.
  init() {
    killAllParticles();

    for (let i = 0; i < SNOW_PARTICLE_COUNT; i++) {
      this.spawn(particles[i], true);
    }
  },

  // spawn снега: частица появляется сверху или в случайной высоте при первом scatter.
  spawn(p, scatter = false) {
    // Часть снежинок мелкая, часть крупная: это создаёт глубину.
    const isTinySnow = Math.random() < 0.5;
    const isBrightFlake = Math.random() < 0.15;

    p.alive = true;
    p.delay = scatter ? random(0.0, 3.5) : random(0.0, 0.25);  // задержка перед началом движения;

    p.x = random(-1.16, 1.16);
    p.y = scatter ? random(-1.15, 1.18) : random(1.05, 1.28);

    p.vx = random(-0.09, 0.09);
    p.vy = isTinySnow ? random(-0.23, -0.48) : random(-0.08, -0.28);

    p.ax = 0;
    p.ay = random(-0.002, -0.018);

    p.maxLife = random(4.0, 10.0);
    p.life = scatter ? random(0.15, p.maxLife) : p.maxLife;

    p.startSize = isTinySnow ? random(4, 8) : random(8, 20);

    if (isBrightFlake) {
      p.startSize *= random(1.2, 1.8);
    }

    p.endSize = p.startSize * random(0.55, 1.05);
    p.size = p.startSize;

    const blue = random(0.78, 1.0);
    const alpha = isBrightFlake ? random(0.75, 1.0) : random(0.38, 0.82);

    setColor(p, blue, blue, 1.0, alpha);

    p.shape = 3;
    p.rotation = random(0, Math.PI * 2);
    p.rotationSpeed = random(-4.5, 4.5);

    p.custom1 = random(0, Math.PI * 2);
    p.custom2 = random(0.5, 1.8);
  },

  // update снега: движение вниз + боковой ветер; после выхода за экран частица рождается сверху.
  update(dt, time) {
    for (let i = 0; i < SNOW_PARTICLE_COUNT; i++) {
      const p = particles[i];

      if (!p.alive) {
        this.spawn(p);
      }

      if (p.delay > 0) {
        p.delay -= dt;
        continue;
      }

      p.vx += Math.sin(time * p.custom2 + p.custom1 + p.y * 4.0) * 0.035 * dt;
      p.vx += Math.cos(time * 0.7 + p.custom1) * 0.012 * dt;

      updateBasicParticle(p, dt);

      p.a = p.baseAlpha;

      if (p.y < -1.24 || p.x < -1.24 || p.x > 1.24) {
        this.spawn(p);
      }
    }
  },
};

/* =========================================================
   12. EFFECT 4: STEAM — 5 СТРУЙ
   ========================================================= */

// Эффект 4: пар. Пять источников снизу, подъём, расширение и синусоидальное изгибание струй.

// ХАРАКТЕРИСТИКИ ЧАСТИЦЫ ПАРА:
//
// Эмиттер: один из пяти источников streamX.
// Движение: вверх + плавное синусоидальное отклонение.
// Жизнь: 3.2–7.2 секунды.
// Размер: растёт от маленького пятна к большому мягкому облаку.
// Прозрачность: плавный fadeIn и fadeOut.
// Цвет: светлый, почти бело-голубой.
// Форма: steamShape.
// custom1 — фаза синуса;
// custom2 — частота изгиба;
// custom3 — амплитуда изгиба;
// custom4 — индивидуальный ветер.

const steamEffect = {
  id: 'steam',
  name: 'Пар',
  description:
    'Реалистичный пар: пять мягких струй поднимаются снизу, расширяются, растворяются и двигаются по синусоидальной траектории.',

  blend: 'alpha',
  clearColor: [0.018, 0.026, 0.04, 1.0],

  streamPositions: [-0.62, -0.31, 0.0, 0.31, 0.62],

  // init пара: создаёт частицы для пяти струй.
  init() {
    killAllParticles();

    for (let i = 0; i < STEAM_PARTICLE_COUNT; i++) {
      this.spawn(particles[i], true);
    }
  },

  // spawn пара: выбирает один из пяти источников и задаёт мягкое движение вверх.
  spawn(p, scatter = false) {
    const startAge = scatter ? random(0.0, 0.9) : 0.0;

    const streamIndex = Math.floor(random(0, this.streamPositions.length));
    const streamX = this.streamPositions[streamIndex];

    p.alive = true;
    p.delay = scatter ? random(0.0, 2.5) : random(0.0, 0.12);

    /*
      Вернули 5 источников пара.
      Каждая частица рождается около одного из пяти streamX.
    */
    p.streamX = streamX;
    p.x = streamX + random(-0.045, 0.045);
    p.y = -1.04 + startAge * random(0.0, 1.85);

    p.vx = random(-0.018, 0.018);
    p.vy = random(0.22, 0.46);

    p.ax = 0.0;
    p.ay = random(0.004, 0.018);

    p.maxLife = random(3.2, 7.2);
    p.life = p.maxLife * (1.0 - startAge * random(0.35, 0.9));

    p.startSize = random(18, 38);
    p.endSize = random(82, 180);
    p.size = p.startSize;

    const brightness = random(0.78, 1.0);

    setColor(
      p,
      brightness * random(0.86, 0.98),
      brightness * random(0.9, 1.0),
      brightness,
      random(0.055, 0.18)
    );

    p.shape = 5;

    p.rotation = random(0, Math.PI * 2);
    p.rotationSpeed = random(-0.45, 0.45);

    /*
      custom1 — фаза синуса
      custom2 — частота синуса
      custom3 — амплитуда изгиба
      custom4 — индивидуальный ветер
    */
    p.custom1 = random(0, Math.PI * 2);
    p.custom2 = random(1.2, 2.8);
    p.custom3 = random(0.12, 0.31);
    p.custom4 = random(-0.09, 0.09);
  },

  // update пара: частица стремится к синусоидальной траектории вокруг своего streamX.
  update(dt, time) {
    for (let i = 0; i < STEAM_PARTICLE_COUNT; i++) {
      const p = particles[i];

      if (!p.alive) {
        this.spawn(p);
      }

      if (p.delay > 0) {
        p.delay -= dt;
        continue;
      }

      const age = 1.0 - p.life / p.maxLife;

      /*
        Эффект частиц оставлен прежним:
        мягкий подъём, расширение, затухание, синусоидальная траектория.
        Отличие: теперь траектория строится вокруг своего streamX.
      */
      const widening = age * age;

      const sinusPath =
        Math.sin(time * p.custom2 + p.custom1 + age * Math.PI * 3.0) *
        p.custom3 *
        widening;

      const slowWind =
        Math.sin(time * 0.55 + p.custom1) * 0.055 + p.custom4 * age;

      const targetX = p.streamX + sinusPath + slowWind;

      p.vx += (targetX - p.x) * 1.8 * dt;

      p.vx += random(-0.018, 0.018) * dt;
      p.vy += random(-0.006, 0.012) * dt;

      p.vx *= 0.985;
      p.vy *= 0.998;

      updateBasicParticle(p, dt);

      // fadeIn — плавное появление частицы в начале жизни.
      // fadeOut — плавное исчезновение ближе к концу.
      // Их произведение даёт естественное растворение пара.
      const fadeIn = smoothStep01(age / 0.22);
      const fadeOut = 1.0 - smoothStep01((age - 0.55) / 0.45);

      p.a = p.baseAlpha * fadeIn * fadeOut;
      p.size = lerp(p.startSize, p.endSize, age);

      if (!p.alive || p.y > 1.26 || Math.abs(p.x) > 1.45) {
        this.spawn(p);
      }
    }
  },
};

/* =========================================================
   13. EFFECT 5: FIREWORK
   ========================================================= */

// Палитры фейерверка: explode() выбирает одну палитру, чтобы взрыв был цветово цельным.

// ХАРАКТЕРИСТИКИ ФЕЙЕРВЕРКА:
//
// Это каскадная система частиц.
// Есть роли:
// role = 'rocket' — ракета летит вверх;
// role = 'spark'  — искра после взрыва;
// role = 'micro'  — маленькая искра, которая может породить микро-вспышку.
//
// Ракета:
// - рождается снизу;
// - летит вверх;
// - имеет отрицательное ay, поэтому замедляется;
// - при смерти вызывает explode().
//
// Взрыв:
// - создаёт много дочерних частиц;
// - направление каждой искры задаётся angle;
// - скорость задаётся speed;
// - pattern меняет форму взрыва;
// - palette задаёт цветовую схему.

const fireworkPalettes = [
  [
    [1.0, 0.2, 0.1],
    [1.0, 0.75, 0.2],
    [1.0, 1.0, 0.8],
  ],
  [
    [0.1, 0.65, 1.0],
    [0.3, 0.95, 1.0],
    [1.0, 1.0, 1.0],
  ],
  [
    [0.7, 0.2, 1.0],
    [1.0, 0.25, 0.9],
    [0.9, 0.8, 1.0],
  ],
  [
    [0.2, 1.0, 0.45],
    [0.8, 1.0, 0.25],
    [1.0, 1.0, 0.7],
  ],
  [
    [1.0, 0.42, 0.05],
    [0.1, 0.9, 1.0],
    [0.95, 0.95, 1.0],
  ],
  [
    [1.0, 0.05, 0.05],
    [0.05, 0.3, 1.0],
    [1.0, 1.0, 1.0],
  ],
];

// Эффект 5: фейерверк. Ракета = родительская частица; взрыв = sub-emitter с искрами.
const fireworkEffect = {
  id: 'firework',
  name: 'Фейерверк',
  description:
    'Фейерверк: разные размеры, плотность, яркость, время жизни, задержки, кольца, сферы, лучи, плакучие хвосты, двойные и каскадные взрывы.',
  blend: 'additive',
  clearColor: [0.0, 0.0, 0.015, 1.0],

  timer: 0,

  // init фейерверка: очищает пул, сбрасывает таймер и запускает несколько первых ракет.
  init() {
    killAllParticles();
    this.timer = 0;

    for (let i = 0; i < 7; i++) {
      this.launchRocket(random(-0.9, 0.9), random(0.0, 1.6));
    }
  },

  // Ищем свободную частицу в общем пуле. Фейерверк создаёт частицы динамически, поэтому это важно.
  findDeadParticle() {
    for (const p of particles) {
      if (!p.alive) {
        return p;
      }
    }

    return null;
  },

  // Ракета — это обычная частица, но с ролью 'rocket'.
  // Её главная задача — долететь до верхней точки и породить взрыв.
  launchRocket(x = random(-0.9, 0.9), delay = 0) {
    const p = this.findDeadParticle();

    if (!p) {
      return;
    }

    p.alive = true;
    p.role = 'rocket';
    p.delay = delay;

    p.x = x;
    p.y = -1.08;

    p.vx = random(-0.16, 0.16);
    p.vy = random(0.85, 1.55);

    p.ax = random(-0.035, 0.035);
    p.ay = random(-0.48, -0.34);

    p.maxLife = random(0.9, 1.75);
    p.life = p.maxLife;

    p.startSize = random(13, 34);
    p.endSize = random(3, 8);
    p.size = p.startSize;

    const brightness = random(0.75, 1.45);

    setColor(
      p,
      1.0 * brightness,
      random(0.62, 0.95) * brightness,
      random(0.2, 0.55) * brightness,
      random(0.7, 1.0)
    );

    p.shape = Math.random() < 0.75 ? 0 : 7;
    p.rotation = random(0, Math.PI * 2);
    p.rotationSpeed = random(-9, 9);
    p.custom1 = Math.floor(random(0, 7));
  },

  // explode — sub-emitter: в точке смерти ракеты рождается много дочерних искр.
  // explode() — это sub-emitter.
  // Он создаёт новые частицы в точке (x, y), где умерла ракета.
  // Поэтому фейерверк состоит из двух этапов:
  // 1) полёт ракеты;
  // 2) рождение множества искр взрыва.
  explode(x, y, force = 1.0, forcedPattern = null, densityMultiplier = 1.0) {
    const palette =
      fireworkPalettes[Math.floor(Math.random() * fireworkPalettes.length)];
    const pattern = forcedPattern ?? Math.floor(random(0, 7));
    // pattern меняет закон распределения искр:
    // 0 — обычный взрыв;
    // 1 — кольцо;
    // 2 — лучи по фиксированным направлениям;
    // 3 — плакучий хвост;
    // 4 — двойное кольцо;
    // 5 — плотный взрыв;
    // 6 — микровспышки.

    const baseCount =
      pattern === 0
        ? 170
        : pattern === 1
        ? 230
        : pattern === 2
        ? 150
        : pattern === 3
        ? 280
        : pattern === 4
        ? 310
        : pattern === 5
        ? 420
        : 240;

    const count = Math.floor(
      baseCount * densityMultiplier * random(0.75, 1.35)
    );

    for (let i = 0; i < count; i++) {
      const p = this.findDeadParticle();

      if (!p) {
        return;
      }

      let angle = random(0, Math.PI * 2);
      let speed = random(0.18, 1.2) * force;

      if (pattern === 1) {
        speed = random(0.68, 1.02) * force;
      }

      if (pattern === 2) {
        angle =
          (Math.floor(random(0, 16)) / 16) * Math.PI * 2 +
          random(-0.035, 0.035);
        speed = random(0.38, 1.45) * force;
      }

      if (pattern === 3) {
        speed = random(0.16, 0.78) * force;
      }

      if (pattern === 4) {
        const ring = Math.random() < 0.5 ? 0.48 : 1.08;
        speed = random(ring - 0.08, ring + 0.12) * force;
      }

      if (pattern === 5) {
        speed = Math.pow(Math.random(), 0.35) * random(0.1, 1.08) * force;
      }

      if (pattern === 6) {
        speed = random(0.25, 1.22) * force;
      }

      const color = pickPaletteColor(palette);
      const brightness = random(0.5, 1.7);
      const lifeScale = random(0.75, 1.45);

      p.alive = true;

      if (pattern === 6 && Math.random() < 0.28) {
        p.role = 'micro';
      } else {
        p.role = 'spark';
      }

      p.delay = random(0.0, 0.18);

      p.x = x + random(-0.025, 0.025);
      p.y = y + random(-0.025, 0.025);

      p.vx = Math.cos(angle) * speed + random(-0.08, 0.08);
      p.vy = Math.sin(angle) * speed + random(-0.08, 0.08);

      p.ax = -p.vx * random(0.04, 0.25);
      p.ay = pattern === 3 ? random(-0.68, -0.48) : random(-0.46, -0.22);

      p.maxLife =
        pattern === 3
          ? random(1.45, 2.7) * lifeScale
          : random(0.58, 1.75) * lifeScale;

      p.life = p.maxLife;

      p.startSize = random(5, 30) * random(0.8, 1.35);
      p.endSize = random(0.5, 3.0);

      setColor(
        p,
        color[0] * brightness,
        color[1] * brightness,
        color[2] * brightness,
        random(0.42, 1.0)
      );

      p.shape = Math.random() < 0.68 ? 4 : 7;
      p.rotation = angle;
      p.rotationSpeed = random(-10.0, 10.0);

      p.custom1 = pattern;
      p.custom2 = random(0.0, 1.0);
      p.custom3 = random(0.0, 1.0);
    }
  },

  // update фейерверка: запускает новые ракеты, двигает существующие и вызывает explode при смерти ракеты.
  update(dt) {
    this.timer += dt;

    if (this.timer > random(0.42, 0.95)) {
      this.timer = 0;

      const rocketsNow = Math.random() < 0.35 ? 2 : 1;

      for (let i = 0; i < rocketsNow; i++) {
        this.launchRocket(random(-0.92, 0.92), random(0.0, 0.22));
      }
    }

    for (const p of particles) {
      if (!p.alive) {
        continue;
      }

      if (p.delay > 0) {
        p.delay -= dt;
        continue;
      }

      updateBasicParticle(p, dt);

      if (p.role === 'rocket') {
        if (
          p.life <= 0.05 ||
          p.vy < random(0.03, 0.11) ||
          p.y > random(0.42, 0.9)
        ) {
          const x = p.x;
          const y = p.y;
          const pattern = p.custom1;

          p.alive = false;

          const density = random(0.8, 1.45);
          const force = random(0.82, 1.35);

          this.explode(x, y, force, pattern, density);

          if (Math.random() < 0.52) {
            this.explode(
              x + random(-0.12, 0.12),
              y + random(-0.12, 0.12),
              random(0.28, 0.6),
              null,
              random(0.35, 0.75)
            );
          }
        }
      }

      if (p.role === 'spark' || p.role === 'micro') {
        p.vx += random(-0.03, 0.03) * dt;
        p.vy += random(-0.03, 0.03) * dt;

        const t = clamp(p.life / p.maxLife, 0, 1);
        p.a = p.baseAlpha * Math.pow(t, 1.35 + p.custom2 * 0.35);

        if (
          p.role === 'micro' &&
          p.life < p.maxLife * 0.45 &&
          Math.random() < 0.01
        ) {
          this.explode(p.x, p.y, random(0.12, 0.28), null, random(0.12, 0.25));

          p.role = 'spark';
        }
      }
    }
  },
};


/* =========================================================
   14. EFFECT 6: NEBULA
   ========================================================= */

// Эффект 6: туманность. Частицы распределены по спиральным рукавам и светятся additive-режимом.

// ХАРАКТЕРИСТИКИ ЧАСТИЦЫ ТУМАННОСТИ:
//
// Эмиттер: не точка, а спиральное распределение.
// Частицы рождаются на рукавах галактики.
// custom1 — текущий угол на спирали;
// custom2 — радиус;
// custom3 — индивидуальное отклонение скорости вращения;
// custom4 — коэффициент скорости вращения.
//
// Жизнь: 2–6.5 секунд.
// Размер: зависит от типа частицы — звезда, ядро или газ.
// Цвет: яркий синий, фиолетовый, розовый или жёлтый.
// Прозрачность: пульсирует по синусу.
// Режим: additive, потому что туманность светится.

const nebulaEffect = {
  id: 'nebula',
  name: 'Космическая туманность',
  description:
    'Оригинальный эффект: галактическая туманность, спиральные рукава, кольца, светящиеся звёзды, газ и пульсация.',
  blend: 'additive',
  clearColor: [0.0, 0.0, 0.025, 1.0],

  // init туманности: создаёт частицы на спиральных рукавах, часть — звёзды, часть — газ.
  init() {
    killAllParticles();

    for (let i = 0; i < NEBULA_PARTICLE_COUNT; i++) {
      this.spawn(particles[i], true);
    }
  },

  // spawn туманности: выбирает рукав, радиус и угол, чтобы частица легла на спираль.
  spawn(p, scatter = false) {
    const arm = Math.floor(random(0, 4));
    const baseAngle = arm * Math.PI * 0.5;
    const radius = scatter ? random(0.05, 1.12) : random(0.72, 1.08);

    const spiralAngle = baseAngle + radius * 4.2 + random(-0.36, 0.36);
    const ellipseY = random(0.48, 0.75);

    p.alive = true;
    p.delay = scatter ? random(0.0, 4.0) : random(0.0, 0.25);

    p.custom1 = spiralAngle;
    p.custom2 = radius;
    p.custom3 = random(-1.0, 1.0);
    p.custom4 = random(0.4, 1.8);

    p.x = Math.cos(spiralAngle) * radius;
    p.y = Math.sin(spiralAngle) * radius * ellipseY;

    p.vx = random(-0.02, 0.02);
    p.vy = random(-0.02, 0.02);

    p.ax = 0;
    p.ay = 0;

    p.maxLife = random(2.0, 6.5);
    p.life = scatter ? random(0.15, p.maxLife) : p.maxLife;

    // isStar — часть частиц выглядит как маленькие звёзды.
    // isCore — частицы около центра крупнее и ярче.
    // Остальные частицы — газовые облака спиральных рукавов.
    const isStar = Math.random() < 0.23;
    const isCore = radius < 0.24;

    if (isStar) {
      p.startSize = random(7, 22);
      p.endSize = random(2, 5);
      p.shape = 0;
    } else if (isCore) {
      p.startSize = random(28, 62);
      p.endSize = random(10, 24);
      p.shape = 7;
    } else {
      p.startSize = random(18, 55);
      p.endSize = random(6, 18);
      p.shape = Math.random() < 0.65 ? 6 : 7;
    }

    p.size = p.startSize;

    const variant = Math.random();
    const brightness = random(0.55, 1.35);

    // Вариант 1: голубая/циановая частица.
    // Такие частицы имитируют холодный светящийся газ.
    if (variant < 0.25) {
      setColor(
        p,
        0.15 * brightness,
        0.75 * brightness,
        1.0 * brightness,
        random(0.32, 0.88)
      );
      // Вариант 2: фиолетовая частица.
      // Красный + синий дают фиолетовый цвет, зелёного мало.
    } else if (variant < 0.5) {
      setColor(
        p,
        0.75 * brightness,
        0.2 * brightness,
        1.0 * brightness,
        random(0.28, 0.78)
      );
      // Вариант 3: розово-пурпурная частица.
      // Красный почти максимальный, синий высокий, зелёный слабый.
    } else if (variant < 0.74) {
      setColor(
        p,
        1.0 * brightness,
        0.22 * brightness,
        0.75 * brightness,
        random(0.26, 0.72)
      );
      // Вариант 4: жёлто-золотая частица.
      // Красный + зелёный дают тёплый жёлтый/золотой оттенок.
    } else {
      setColor(
        p,
        1.0 * brightness,
        0.85 * brightness,
        0.35 * brightness,
        random(0.22, 0.66)
      );
    }

    p.rotation = random(0, Math.PI * 2);
    p.rotationSpeed = random(-2.8, 2.8);
  },

  // update туманности: частицы вращаются, пульсируют и стремятся к целевой точке спирали.
  update(dt, time) {
    for (let i = 0; i < NEBULA_PARTICLE_COUNT; i++) {
      const p = particles[i];

      if (!p.alive) {
        this.spawn(p);
      }

      if (p.delay > 0) {
        p.delay -= dt;
        continue;
      }

      const spinSpeed = 0.34 + p.custom4 * 0.12;
      const pulse = Math.sin(time * 2.2 + p.custom1 * 2.0) * 0.035;

      p.custom1 += dt * spinSpeed * (1.0 + p.custom3 * 0.18);
      p.custom2 += pulse * dt;

      p.custom2 = clamp(p.custom2, 0.04, 1.18);

      const radius = p.custom2;
      const angle = p.custom1 + Math.sin(time * 0.7 + radius * 5.0) * 0.08;

      const targetX = Math.cos(angle) * radius;
      const targetY = Math.sin(angle) * radius * 0.62;

      p.vx += (targetX - p.x) * 1.8 * dt + random(-0.02, 0.02) * dt;
      p.vy += (targetY - p.y) * 1.8 * dt + random(-0.02, 0.02) * dt;

      p.vx *= 0.965;
      p.vy *= 0.965;

      p.x += p.vx;
      p.y += p.vy;

      p.rotation += p.rotationSpeed * dt;
      p.life -= dt;

      const t = clamp(p.life / p.maxLife, 0, 1);
      const glowPulse = 0.72 + Math.sin(time * 4.0 + p.custom1) * 0.28;

      p.size = lerp(p.endSize, p.startSize, t) * glowPulse;
      p.a = p.baseAlpha * Math.sin((1.0 - t) * Math.PI) * glowPulse;

      if (p.life <= 0 || Math.abs(p.x) > 1.35 || Math.abs(p.y) > 1.35) {
        this.spawn(p);
      }
    }
  },
};



/* =========================================================
   15. EFFECT 7: OPTIMIZATION TEST
   ========================================================= */

   /*
  ДОП. ЗАДАНИЕ: ОПТИМИЗАЦИЯ 5000 ЧАСТИЦ.

  Здесь сравниваются два способа рисования одной и той же системы частиц.

  1) ДО оптимизации:
     каждая частица рисуется отдельным gl.drawArrays().
     5000 частиц = 5000 draw calls.
     Это медленнее, потому что CPU 5000 раз отправляет команду GPU.

  2) ПОСЛЕ оптимизации:
     используется instancing.
     Одна геометрия квадрата частицы повторяется 5000 раз.
     Для каждой копии отдельно задаются position, color, size, rotation.
     5000 частиц рисуются одним gl.drawArraysInstanced().

  Смысл оптимизации:
  уменьшаем количество draw calls с 5000 до 1.
  Поэтому CPU меньше тратит времени на отправку команд,
  а GPU быстрее получает данные и рисует частицы пачкой.
*/


// ХАРАКТЕРИСТИКИ ЧАСТИЦ В ОПТИМИЗАЦИОННОМ ТЕСТЕ:
//
// Это отдельная система из ровно 5000 частиц.
// Количество частиц не уменьшается.
// Каждая частица имеет:
// - позицию optX/optY;
// - скорость optVX/optVY;
// - размер optSize;
// - базовый размер optBaseSize;
// - время жизни optLife;
// - максимальную жизнь optMaxLife;
// - прозрачность optBaseAlpha;
// - поворот optRotation;
// - скорость вращения optRotationSpeed;
// - цвет optColor.
//
// После смерти частица сразу перерождается через respawnOptimizationParticle().
// Это сохраняет постоянные 5000 частиц для честного сравнения:
// ДО — 5000 draw calls;
// ПОСЛЕ — 1 drawArraysInstanced.

/*
  Количество частиц в дополнительном задании по оптимизации.
  По условию нужно 5000 частиц, поэтому здесь стоит 5000.

  Где менять:
  - если преподаватель попросит другой объём теста, поменяй OPT_COUNT.
*/
// Пункт 7 по заданию: ровно 5000 частиц для сравнения обычного рендера и instancing.
const OPT_COUNT = 5000;
// Сколько секунд измеряется каждая фаза: ДО и ПОСЛЕ.
const OPT_BENCHMARK_SECONDS = 5.0;

// TypedArray нужен для производительности.
// Такие массивы удобно и быстро отправлять в GPU-буферы.
const optX = new Float32Array(OPT_COUNT);
const optY = new Float32Array(OPT_COUNT);
const optVX = new Float32Array(OPT_COUNT);
const optVY = new Float32Array(OPT_COUNT);
const optSize = new Float32Array(OPT_COUNT);
const optBaseSize = new Float32Array(OPT_COUNT);
const optLife = new Float32Array(OPT_COUNT);
const optMaxLife = new Float32Array(OPT_COUNT);
const optBaseAlpha = new Float32Array(OPT_COUNT);
const optRotation = new Float32Array(OPT_COUNT);
const optRotationSpeed = new Float32Array(OPT_COUNT);
const optColor = new Float32Array(OPT_COUNT * 4);

const instancePositionData = new Float32Array(OPT_COUNT * 2);
const instanceColorData = new Float32Array(OPT_COUNT * 4);
const instanceSizeData = new Float32Array(OPT_COUNT);
const instanceRotationData = new Float32Array(OPT_COUNT);

const beforeSingleVao = gl.createVertexArray();
const beforeSingleQuadBuffer = gl.createBuffer();

gl.bindVertexArray(beforeSingleVao);

gl.bindBuffer(gl.ARRAY_BUFFER, beforeSingleQuadBuffer);
gl.bufferData(
  gl.ARRAY_BUFFER,
  new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]),
  gl.STATIC_DRAW
);

gl.vertexAttribPointer(
  beforeSingleLocations.quadCorner,
  2,
  gl.FLOAT,
  false,
  0,
  0
);
gl.enableVertexAttribArray(beforeSingleLocations.quadCorner);

gl.bindVertexArray(null);

const instancedVao = gl.createVertexArray();
const quadCornerBuffer = gl.createBuffer();
const instancePositionBuffer = gl.createBuffer();
const instanceColorBuffer = gl.createBuffer();
const instanceSizeBuffer = gl.createBuffer();
const instanceRotationBuffer = gl.createBuffer();

gl.bindVertexArray(instancedVao);

gl.bindBuffer(gl.ARRAY_BUFFER, quadCornerBuffer);
gl.bufferData(
  gl.ARRAY_BUFFER,
  new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]),
  gl.STATIC_DRAW
);

gl.vertexAttribPointer(instancedLocations.quadCorner, 2, gl.FLOAT, false, 0, 0);
gl.enableVertexAttribArray(instancedLocations.quadCorner);

gl.bindBuffer(gl.ARRAY_BUFFER, instancePositionBuffer);
gl.vertexAttribPointer(
  instancedLocations.instancePosition,
  2,
  gl.FLOAT,
  false,
  0,
  0
);
gl.enableVertexAttribArray(instancedLocations.instancePosition);
gl.vertexAttribDivisor(instancedLocations.instancePosition, 1);

gl.bindBuffer(gl.ARRAY_BUFFER, instanceColorBuffer);
gl.vertexAttribPointer(
  instancedLocations.instanceColor,
  4,
  gl.FLOAT,
  false,
  0,
  0
);
gl.enableVertexAttribArray(instancedLocations.instanceColor);
gl.vertexAttribDivisor(instancedLocations.instanceColor, 1);

gl.bindBuffer(gl.ARRAY_BUFFER, instanceSizeBuffer);
gl.vertexAttribPointer(
  instancedLocations.instanceSize,
  1,
  gl.FLOAT,
  false,
  0,
  0
);
gl.enableVertexAttribArray(instancedLocations.instanceSize);
gl.vertexAttribDivisor(instancedLocations.instanceSize, 1);

gl.bindBuffer(gl.ARRAY_BUFFER, instanceRotationBuffer);
gl.vertexAttribPointer(
  instancedLocations.instanceRotation,
  1,
  gl.FLOAT,
  false,
  0,
  0
);
gl.enableVertexAttribArray(instancedLocations.instanceRotation);
gl.vertexAttribDivisor(instancedLocations.instanceRotation, 1);

gl.bindVertexArray(null);

// respawnOptimizationParticle() задаёт одной частице новые стартовые характеристики.
// Это не создаёт новый объект, а переиспользует существующий индекс в массивах.
// Так система не расходует память каждый кадр.
function respawnOptimizationParticle(index, scatter = false) {
  /*
    Для доп. задания это всё ещё одна система из 5000 частиц.
    Частицы не удаляются из массива: каждая имеет время жизни, плавно гаснет,
    после смерти сразу перерождается. Так сохраняется постоянное число 5000,
    но система получает нормальный жизненный цикл spawn → update → respawn.
  */
  const angle = random(0, Math.PI * 2);
  const radius = Math.sqrt(Math.random()) * 0.92;

  optX[index] = Math.cos(angle) * radius;
  optY[index] = Math.sin(angle) * radius * 0.72;

  optVX[index] = random(-0.34, 0.34);
  optVY[index] = random(-0.34, 0.34);

  optBaseSize[index] = random(3.5, 10.5);
  optSize[index] = optBaseSize[index] * random(0.75, 1.15);

  optRotation[index] = random(0, Math.PI * 2);
  optRotationSpeed[index] = random(-4.5, 4.5);

  optMaxLife[index] = random(2.4, 6.2);
  optLife[index] = scatter ? random(0.15, optMaxLife[index]) : optMaxLife[index];

  const colorMode = Math.random();

  if (colorMode < 0.33) {
    optColor[index * 4 + 0] = random(0.2, 0.55);
    optColor[index * 4 + 1] = random(0.65, 1.0);
    optColor[index * 4 + 2] = 1.0;
  } else if (colorMode < 0.66) {
    optColor[index * 4 + 0] = random(0.85, 1.0);
    optColor[index * 4 + 1] = random(0.22, 0.55);
    optColor[index * 4 + 2] = random(0.9, 1.0);
  } else {
    optColor[index * 4 + 0] = 1.0;
    optColor[index * 4 + 1] = random(0.55, 0.92);
    optColor[index * 4 + 2] = random(0.15, 0.38);
  }

  optBaseAlpha[index] = random(0.35, 0.9);
  optColor[index * 4 + 3] = optBaseAlpha[index];
}

// Эффект 7: один и тот же рой 5000 частиц рисуется двумя способами 
// для сравнения производительности.
const optimizeEffect = {
  id: 'optimize',
  name: 'Оптимизация: плазменный рой 5000',
  description:
    'Экран 7: одна система из 5000 частиц. Сравнение: ДО — 5000 draw calls, ПОСЛЕ — 1 draw call через instancing. Анализ ведём по draw calls и ms/кадр; FPS может упираться в браузер/монитор.',
  blend: 'additive',
  clearColor: [0.0, 0.0, 0.018, 1.0],
  customRender: true,

  phase: 'before',
  phaseTime: 0,

  beforeFpsSamples: [],
  afterFpsSamples: [],

  beforeMsSamples: [],
  afterMsSamples: [],

  beforeAverageFps: 0,
  afterAverageFps: 0,

  beforeAverageMs: 0,
  afterAverageMs: 0,

  lastMeasuredFrameMs: 0,

  init() {
    killAllParticles();

    this.phase = 'before';
    this.phaseTime = 0;

    this.beforeFpsSamples = [];
    this.afterFpsSamples = [];

    this.beforeMsSamples = [];
    this.afterMsSamples = [];

    this.beforeAverageFps = 0;
    this.afterAverageFps = 0;

    this.beforeAverageMs = 0;
    this.afterAverageMs = 0;

    this.lastMeasuredFrameMs = 0;

    for (let i = 0; i < OPT_COUNT; i++) {
      respawnOptimizationParticle(i, true);
    }

    drawFpsGraph(
      [],
      [],
      [],
      [],
      'Идёт замер: ДО = 5000 draw calls, ПОСЛЕ = 1 draw call через instancing'
    );
  },

  update(dt, time, fps) {
    this.phaseTime += dt;

    updateOptimizationParticles(dt, time);

    if (this.phase === 'before') {
      if (this.phaseTime > 0.6) {
        this.beforeFpsSamples.push(fps);
        this.beforeMsSamples.push(this.lastMeasuredFrameMs);
      }

      if (this.phaseTime >= OPT_BENCHMARK_SECONDS) {
        this.beforeAverageFps = average(this.beforeFpsSamples);
        this.beforeAverageMs = average(this.beforeMsSamples);

        this.phase = 'after';
        this.phaseTime = 0;
      }
    } else if (this.phase === 'after') {
      if (this.phaseTime > 0.6) {
        this.afterFpsSamples.push(fps);
        this.afterMsSamples.push(this.lastMeasuredFrameMs);
      }

      if (this.phaseTime >= OPT_BENCHMARK_SECONDS) {
        this.afterAverageFps = average(this.afterFpsSamples);
        this.afterAverageMs = average(this.afterMsSamples);

        this.phase = 'done';
        this.phaseTime = 0;
      }
    } else {
      this.afterFpsSamples.push(fps);
      this.afterMsSamples.push(this.lastMeasuredFrameMs);

      if (this.afterFpsSamples.length > 240) {
        this.afterFpsSamples.shift();
      }

      if (this.afterMsSamples.length > 240) {
        this.afterMsSamples.shift();
      }

      this.afterAverageFps = average(this.afterFpsSamples);
      this.afterAverageMs = average(this.afterMsSamples);
    }

    drawFpsGraph(
      this.beforeFpsSamples,
      this.afterFpsSamples,
      this.beforeMsSamples,
      this.afterMsSamples,
      this.getGraphLabel()
    );
  },

  render() {
    const clear = this.clearColor;

    gl.viewport(0, 0, canvas.width, canvas.height);
    gl.clearColor(clear[0], clear[1], clear[2], clear[3]);
    gl.clear(gl.COLOR_BUFFER_BIT);

    gl.disable(gl.DEPTH_TEST);

    gl.enable(gl.BLEND);
    gl.blendFunc(gl.SRC_ALPHA, gl.ONE);

    if (this.phase === 'before') {
      renderOptimizationBeforeSingleDrawCalls();
    } else {
      renderOptimizationInstanced();
    }
  },

  getGraphLabel() {
    if (this.phase === 'before') {
      return `ДО instancing: 5000 draw calls | замер ${this.phaseTime.toFixed(
        1
      )} / ${OPT_BENCHMARK_SECONDS}s`;
    }

    if (this.phase === 'after') {
      return `ПОСЛЕ instancing: 1 draw call | замер ${this.phaseTime.toFixed(
        1
      )} / ${OPT_BENCHMARK_SECONDS}s`;
    }

    const fpsGain =
      this.beforeAverageFps > 0
        ? this.afterAverageFps / this.beforeAverageFps
        : 0;

    const msGain =
      this.afterAverageMs > 0 ? this.beforeAverageMs / this.afterAverageMs : 0;

    return `FPS: ${this.beforeAverageFps.toFixed(
      1
    )} → ${this.afterAverageFps.toFixed(
      1
    )} | ms: ${this.beforeAverageMs.toFixed(2)} → ${this.afterAverageMs.toFixed(
      2
    )} | ускорение: ${Math.max(fpsGain, msGain).toFixed(2)}x`;
  },

  getStatusText() {
    if (this.phase === 'before') {
      return `ДО: 5000 calls | ${this.phaseTime.toFixed(1)}s`;
    }

    if (this.phase === 'after') {
      return `ПОСЛЕ: 1 instanced call | ${this.phaseTime.toFixed(1)}s`;
    }

    const fpsGain =
      this.beforeAverageFps > 0
        ? this.afterAverageFps / this.beforeAverageFps
        : 0;

    const msGain =
      this.afterAverageMs > 0 ? this.beforeAverageMs / this.afterAverageMs : 0;

    return `До ${this.beforeAverageFps.toFixed(1)} FPS / ${this.beforeAverageMs.toFixed(
      2
    )} ms → После ${this.afterAverageFps.toFixed(1)} FPS / ${this.afterAverageMs.toFixed(
      2
    )} ms | ×${Math.max(fpsGain, msGain).toFixed(2)}`;
  },
};


// Обновляет физику 5000 частиц: жизнь, перерождение, вихревое движение, размер и альфу.
function updateOptimizationParticles(dt, time) {
  for (let i = 0; i < OPT_COUNT; i++) {
    optLife[i] -= dt;

    if (optLife[i] <= 0) {
      respawnOptimizationParticle(i, false);
    }

    const age = 1.0 - clamp(optLife[i] / Math.max(optMaxLife[i], 0.0001), 0, 1);
    const fadeIn = smoothStep01(age / 0.18);
    const fadeOut = 1.0 - smoothStep01((age - 0.72) / 0.28);
    const lifeAlpha = clamp(fadeIn * fadeOut, 0.05, 1.0);

    const swirl =
      Math.sin(time * 1.7 + i * 0.013) * 0.18 +
      Math.cos(time * 1.1 + i * 0.021) * 0.12;

    optVX[i] += -optY[i] * swirl * dt;
    optVY[i] += optX[i] * swirl * dt;

    optVX[i] += random(-0.12, 0.12) * dt;
    optVY[i] += random(-0.12, 0.12) * dt;

    optVX[i] *= 0.993;
    optVY[i] *= 0.993;

    optX[i] += optVX[i] * dt;
    optY[i] += optVY[i] * dt;

    optRotation[i] += optRotationSpeed[i] * dt;
    optSize[i] = optBaseSize[i] * (0.72 + lifeAlpha * 0.42);
    optColor[i * 4 + 3] = optBaseAlpha[i] * lifeAlpha;

    if (optX[i] < -1.05 || optX[i] > 1.05) {
      optVX[i] *= -0.9;
      optX[i] = clamp(optX[i], -1.05, 1.05);
    }

    if (optY[i] < -1.05 || optY[i] > 1.05) {
      optVY[i] *= -0.9;
      optY[i] = clamp(optY[i], -1.05, 1.05);
    }
  }
}


// Медленный вариант: 5000 раз меняем uniform и вызываем gl.drawArrays для одной частицы.
function renderOptimizationBeforeSingleDrawCalls() {
  gl.useProgram(beforeSingleProgram);

  gl.uniform2f(
    beforeSingleLocations.pixelToClip,
    2 / canvas.width,
    2 / canvas.height
  );

  gl.bindVertexArray(beforeSingleVao);

  for (let i = 0; i < OPT_COUNT; i++) {
    gl.uniform2f(beforeSingleLocations.position, optX[i], optY[i]);

    gl.uniform4f(
      beforeSingleLocations.color,
      optColor[i * 4 + 0],
      optColor[i * 4 + 1],
      optColor[i * 4 + 2],
      optColor[i * 4 + 3]
    );

    gl.uniform1f(beforeSingleLocations.size, optSize[i]);
    gl.uniform1f(beforeSingleLocations.rotation, optRotation[i]);

    gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
  }

  gl.bindVertexArray(null);
}




// Быстрый вариант: заполняем per-instance буферы и рисуем все 5000 частиц одним вызовом.
function renderOptimizationInstanced() {
  for (let i = 0; i < OPT_COUNT; i++) {
    instancePositionData[i * 2 + 0] = optX[i];
    instancePositionData[i * 2 + 1] = optY[i];

    instanceColorData[i * 4 + 0] = optColor[i * 4 + 0];
    instanceColorData[i * 4 + 1] = optColor[i * 4 + 1];
    instanceColorData[i * 4 + 2] = optColor[i * 4 + 2];
    instanceColorData[i * 4 + 3] = optColor[i * 4 + 3];

    instanceSizeData[i] = optSize[i];
    instanceRotationData[i] = optRotation[i];
  }

  gl.useProgram(instancedProgram);

  gl.uniform2f(
    instancedLocations.pixelToClip,
    2 / canvas.width,
    2 / canvas.height
  );

  gl.bindVertexArray(instancedVao);

  gl.bindBuffer(gl.ARRAY_BUFFER, instancePositionBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, instancePositionData, gl.DYNAMIC_DRAW);

  gl.bindBuffer(gl.ARRAY_BUFFER, instanceColorBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, instanceColorData, gl.DYNAMIC_DRAW);

  gl.bindBuffer(gl.ARRAY_BUFFER, instanceSizeBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, instanceSizeData, gl.DYNAMIC_DRAW);

  gl.bindBuffer(gl.ARRAY_BUFFER, instanceRotationBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, instanceRotationData, gl.DYNAMIC_DRAW);

  // Главная строка instancing.
  // TRIANGLE_STRIP из 4 вершин — это один квадрат частицы.
  // OPT_COUNT = 5000 говорит GPU нарисовать этот квадрат 5000 раз.
  // Благодаря vertexAttribDivisor(..., 1) каждая копия получает свои position/color/size/rotation.
  gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, OPT_COUNT);

  gl.bindVertexArray(null);
}


// Среднее значение для FPS и ms/кадр на графиках.
function average(values) {
  if (!values.length) {
    return 0;
  }

  let sum = 0;

  for (const value of values) {
    sum += value;
  }

  return sum / values.length;
}



/* =========================================================
   16. GRAPH Графики
   ========================================================= */

// Рисует весь нижний блок пункта 7: карточки, столбцы и настоящие линейные графики.
function drawFpsGraph(
  beforeFps = [],
  afterFps = [],
  beforeMs = [],
  afterMs = [],
  label = ''
) {
  /*
    Экран 7 теперь содержит два типа визуализации:
    1) столбцы для draw calls и среднего времени кадра;
    2) настоящие линейные графики FPS и ms/кадр во времени.
  */

  const dpr = graphCanvas.width / Math.max(1, graphCanvas.clientWidth);
  graphCtx.setTransform(dpr, 0, 0, dpr, 0, 0);

  const width = graphCanvas.clientWidth;
  const height = graphCanvas.clientHeight;

  graphCtx.clearRect(0, 0, width, height);

  const beforeAvgFps = average(beforeFps);
  const afterAvgFps = average(afterFps);
  const beforeAvgMs = average(beforeMs);
  const afterAvgMs = average(afterMs);
  const speedup = beforeAvgMs > 0 && afterAvgMs > 0 ? beforeAvgMs / afterAvgMs : 0;

  const pad = Math.max(10, Math.min(16, width * 0.013));
  const gap = 8;

  const beforeColor = '#ffbd63';
  const beforeBar = '#ff6570';
  const afterColor = '#7dff9b';
  const afterBar = '#4aa3ff';
  const gridColor = 'rgba(148,163,184,0.18)';
  const textStrong = 'rgba(248,250,252,0.96)';
  const textSoft = 'rgba(203,213,225,0.72)';

  const bg = graphCtx.createLinearGradient(0, 0, width, height);
  bg.addColorStop(0, '#0b1020');
  bg.addColorStop(0.55, '#101827');
  bg.addColorStop(1, '#07111f');
  graphCtx.fillStyle = bg;
  graphCtx.fillRect(0, 0, width, height);

  function roundedRect(x, y, w, h, r) {
    const radius = Math.max(0, Math.min(r, w / 2, h / 2));
    graphCtx.beginPath();
    graphCtx.moveTo(x + radius, y);
    graphCtx.lineTo(x + w - radius, y);
    graphCtx.quadraticCurveTo(x + w, y, x + w, y + radius);
    graphCtx.lineTo(x + w, y + h - radius);
    graphCtx.quadraticCurveTo(x + w, y + h, x + w - radius, y + h);
    graphCtx.lineTo(x + radius, y + h);
    graphCtx.quadraticCurveTo(x, y + h, x, y + h - radius);
    graphCtx.lineTo(x, y + radius);
    graphCtx.quadraticCurveTo(x, y, x + radius, y);
    graphCtx.closePath();
  }

  function drawPanel(x, y, w, h, alpha = 0.055) {
    roundedRect(x, y, w, h, 12);
    graphCtx.fillStyle = `rgba(255,255,255,${alpha})`;
    graphCtx.fill();
    graphCtx.strokeStyle = 'rgba(148,163,184,0.18)';
    graphCtx.lineWidth = 1;
    graphCtx.stroke();
  }

  function drawLabel(text, x, y, color = textSoft, size = 10.5, weight = 'normal') {
    graphCtx.font = `${weight} ${size}px Arial`;
    graphCtx.fillStyle = color;
    graphCtx.fillText(text, x, y);
  }

  function drawValue(text, x, y, color = textStrong, size = 18) {
    graphCtx.font = `900 ${size}px Arial`;
    graphCtx.fillStyle = color;
    graphCtx.fillText(text, x, y);
  }

  function formatFps(v) {
    return v > 0 ? v.toFixed(1) : '...';
  }

  function formatMs(v) {
    return v > 0 ? v.toFixed(2) : '...';
  }

  /* ------------------------- HEADER ------------------------- */

  const headerH = 31;
  drawLabel('ДОП. ЗАДАНИЕ: ОПТИМИЗАЦИЯ 5000 ЧАСТИЦ', pad, 16, textStrong, 13.5, 'bold');
  drawLabel('Столбцы показывают средние значения, линии ниже — реальный ход замера во времени.', pad, 30, textSoft, 10);

  graphCtx.textAlign = 'right';
  drawLabel(
    speedup > 0
      ? `итог: ${formatMs(beforeAvgMs)} → ${formatMs(afterAvgMs)} ms | ×${speedup.toFixed(2)}`
      : label || 'идёт замер...',
    width - pad,
    22,
    speedup > 0 ? afterColor : textSoft,
    12,
    'bold'
  );
  graphCtx.textAlign = 'left';

  /* --------------------- PIPELINE STRIP --------------------- */

  const stripY = headerH + 5;
  const stripH = 34;
  drawPanel(pad, stripY, width - pad * 2, stripH, 0.045);

  const boxH = stripH - 12;
  const boxY = stripY + 6;
  const sideW = Math.min(330, (width - pad * 2 - 82) / 2);
  const leftX = pad + 12;
  const rightX = width - pad - 12 - sideW;
  const arrowY = stripY + stripH / 2;

  roundedRect(leftX, boxY, sideW, boxH, 9);
  graphCtx.fillStyle = 'rgba(255,189,99,0.15)';
  graphCtx.fill();
  graphCtx.strokeStyle = 'rgba(255,189,99,0.38)';
  graphCtx.stroke();
  drawLabel('ДО: 5000 draw calls', leftX + 10, boxY + boxH / 2 + 4, beforeColor, 11.5, 'bold');

  graphCtx.strokeStyle = 'rgba(203,213,225,0.48)';
  graphCtx.lineWidth = 2;
  graphCtx.beginPath();
  graphCtx.moveTo(leftX + sideW + 18, arrowY);
  graphCtx.lineTo(rightX - 18, arrowY);
  graphCtx.stroke();
  graphCtx.beginPath();
  graphCtx.moveTo(rightX - 25, arrowY - 6);
  graphCtx.lineTo(rightX - 16, arrowY);
  graphCtx.lineTo(rightX - 25, arrowY + 6);
  graphCtx.stroke();
  drawLabel('instancing', leftX + sideW + 28, arrowY - 7, textSoft, 10, 'bold');

  roundedRect(rightX, boxY, sideW, boxH, 9);
  graphCtx.fillStyle = 'rgba(125,255,155,0.14)';
  graphCtx.fill();
  graphCtx.strokeStyle = 'rgba(125,255,155,0.38)';
  graphCtx.stroke();
  drawLabel('ПОСЛЕ: 1 draw call', rightX + 10, boxY + boxH / 2 + 4, afterColor, 11.5, 'bold');

  /* ------------------------ KPI CARDS ------------------------ */

  const cardsY = stripY + stripH + 6;
  const cardsH = Math.max(62, Math.min(70, height * 0.21));
  const cardW = (width - pad * 2 - gap * 3) / 4;

  function drawMetricCard(index, title, value, hint, color) {
    const x = pad + index * (cardW + gap);
    drawPanel(x, cardsY, cardW, cardsH, 0.06);
    roundedRect(x + 8, cardsY + 8, 5, cardsH - 16, 3);
    graphCtx.fillStyle = color;
    graphCtx.fill();
    drawLabel(title, x + 20, cardsY + 18, textSoft, 9.6, 'bold');
    drawValue(value, x + 20, cardsY + 43, color, 17);
    drawLabel(hint, x + 20, cardsY + cardsH - 9, 'rgba(203,213,225,0.56)', 8.5);
  }

  drawMetricCard(0, 'DRAW CALLS ДО', '5000', 'по вызову на частицу', beforeColor);
  drawMetricCard(1, 'DRAW CALLS ПОСЛЕ', '1', 'одна команда', afterColor);
  drawMetricCard(2, 'ВРЕМЯ КАДРА', `${formatMs(beforeAvgMs)} → ${formatMs(afterAvgMs)} ms`, 'среднее ms/кадр', '#9be37d');
  drawMetricCard(3, 'УСКОРЕНИЕ', speedup > 0 ? `×${speedup.toFixed(2)}` : '...', 'по времени кадра', '#93c5fd');

  /* ----------------------- BAR CHARTS ----------------------- */

  const barsY = cardsY + cardsH + 6;
  const barsH = Math.max(58, Math.min(66, height * 0.18));
  const halfW = (width - pad * 2 - gap) / 2;

  function drawBarChart(x, title, beforeValue, afterValue, beforeText, afterText, maxValue) {
    drawPanel(x, barsY, halfW, barsH, 0.052);
    drawLabel(title, x + 11, barsY + 16, textStrong, 10.5, 'bold');

    const labelX = x + 12;
    const barX = x + 78;
    const barW = halfW - 94;
    const barH = Math.max(8, Math.min(12, barsH * 0.2));
    const y1 = barsY + 23;
    const y2 = y1 + barH + 6;

    function row(y, label, value, color, text) {
      drawLabel(label, labelX, y + barH - 1, textSoft, 9.5, 'bold');
      roundedRect(barX, y, barW, barH, 6);
      graphCtx.fillStyle = 'rgba(255,255,255,0.08)';
      graphCtx.fill();
      const normalized = clamp(value / Math.max(maxValue, 0.0001), 0, 1);
      const fillW = Math.max(value > 0 ? 4 : 0, barW * normalized);
      roundedRect(barX, y, fillW, barH, 6);
      graphCtx.fillStyle = color;
      graphCtx.fill();
      drawLabel(text, barX + 6, y + barH - 1, '#ffffff', 8.8, 'bold');
    }

    row(y1, 'до', beforeValue, beforeBar, beforeText);
    row(y2, 'после', afterValue, afterBar, afterText);
  }

  drawBarChart(
    pad,
    'Столбцы: draw calls',
    5000,
    1,
    '5000',
    '1',
    5000
  );

  drawBarChart(
    pad + halfW + gap,
    'Столбцы: время кадра',
    beforeAvgMs,
    afterAvgMs,
    `${formatMs(beforeAvgMs)} ms`,
    `${formatMs(afterAvgMs)} ms`,
    Math.max(1, beforeAvgMs, afterAvgMs) * 1.12
  );

  /* ----------------------- LINE CHARTS ---------------------- */

  const linesY = barsY + barsH + 6;
  const linesH = Math.max(50, height - linesY - 8);

  function drawLineChart(x, y, w, h, title, beforeValues, afterValues, unit, lowerIsBetter) {
    drawPanel(x, y, w, h, 0.052);
    drawLabel(title, x + 11, y + 17, textStrong, 10.2, 'bold');

    const plotX = x + 36;
    const plotY = y + 29;
    const plotW = w - 52;
    const plotH = Math.max(28, h - 44);

    graphCtx.strokeStyle = gridColor;
    graphCtx.lineWidth = 1;
    for (let i = 0; i <= 2; i++) {
      const yy = plotY + (plotH * i) / 2;
      graphCtx.beginPath();
      graphCtx.moveTo(plotX, yy);
      graphCtx.lineTo(plotX + plotW, yy);
      graphCtx.stroke();
    }

    const allValues = beforeValues.concat(afterValues).filter((value) => Number.isFinite(value) && value > 0);

    if (allValues.length < 2) {
      drawLabel('идёт накопление данных...', plotX + 8, plotY + plotH / 2 + 4, textSoft, 10);
      return;
    }

    let minValue = Math.min(...allValues);
    let maxValue = Math.max(...allValues);

    if (unit === 'FPS') {
      minValue = Math.max(0, Math.min(minValue, Math.min(beforeAvgFps || maxValue, afterAvgFps || maxValue)) * 0.92);
      maxValue = Math.max(maxValue, 30, beforeAvgFps, afterAvgFps) * 1.08;
    } else {
      minValue = 0;
      maxValue = Math.max(maxValue, beforeAvgMs, afterAvgMs, 0.1) * 1.15;
    }

    const totalLength = Math.max(2, beforeValues.length + afterValues.length);
    const beforeEndRatio = beforeValues.length / totalLength;
    const separatorX = plotX + plotW * beforeEndRatio;

    graphCtx.strokeStyle = 'rgba(226,232,240,0.34)';
    graphCtx.setLineDash([4, 4]);
    graphCtx.beginPath();
    graphCtx.moveTo(separatorX, plotY);
    graphCtx.lineTo(separatorX, plotY + plotH);
    graphCtx.stroke();
    graphCtx.setLineDash([]);

    function pointY(value) {
      const t = clamp((value - minValue) / Math.max(maxValue - minValue, 0.0001), 0, 1);
      return plotY + plotH - t * plotH;
    }

    function drawSeries(values, offset, color) {
      if (values.length < 2) {
        return;
      }

      graphCtx.strokeStyle = color;
      graphCtx.lineWidth = 2;
      graphCtx.beginPath();

      let started = false;
      for (let i = 0; i < values.length; i++) {
        const value = values[i];
        if (!Number.isFinite(value) || value <= 0) {
          continue;
        }

        const sampleIndex = offset + i;
        const px = plotX + (sampleIndex / Math.max(totalLength - 1, 1)) * plotW;
        const py = pointY(value);

        if (!started) {
          graphCtx.moveTo(px, py);
          started = true;
        } else {
          graphCtx.lineTo(px, py);
        }
      }

      graphCtx.stroke();
    }

    drawSeries(beforeValues, 0, beforeColor);
    drawSeries(afterValues, beforeValues.length, afterColor);

    drawLabel(`max ${maxValue.toFixed(unit === 'FPS' ? 0 : 2)} ${unit}`, plotX, plotY - 6, textSoft, 8.2);
    drawLabel(`min ${minValue.toFixed(unit === 'FPS' ? 0 : 2)} ${unit}`, plotX, Math.min(y + h - 5, plotY + plotH + 12), textSoft, 8.2);

    graphCtx.textAlign = 'right';
    drawLabel('ДО', Math.max(plotX + 25, separatorX - 7), y + 15, beforeColor, 9, 'bold');
    drawLabel('ПОСЛЕ', plotX + plotW, y + 15, afterColor, 9, 'bold');
    graphCtx.textAlign = 'left';
  }

  drawLineChart(
    pad,
    linesY,
    halfW,
    linesH,
    'Линейный график FPS во времени',
    beforeFps,
    afterFps,
    'FPS',
    false
  );

  drawLineChart(
    pad + halfW + gap,
    linesY,
    halfW,
    linesH,
    'Линейный график ms/кадр во времени',
    beforeMs,
    afterMs,
    'ms',
    true
  );
}



/* =========================================================
   17. EFFECT LIST
   ========================================================= */

// Справка для правой панели. Это текст для защиты: теория + что происходит в каждом эффекте.
const effectReferenceInfo = {
  sparkler: {
    sections: [
      {
        title: 'Из чего состоит',
        text: 'Один источник в центре выпускает около 1050 искр. Каждая искра хранит позицию, скорость, ускорение, время жизни, размер, цвет, поворот и индивидуальную фазу шума.',
      },
      {
        title: 'Как движется',
        text: 'Искра рождается с произвольным направлением и скоростью, затем замедляется, немного дрожит от турбулентности и гаснет по времени жизни. Если частица улетела далеко или умерла, она пересоздаётся.',
      },
      {
        title: 'Следы искр',
        text: 'У каждой искры хранится короткая история прошлых координат. По этой истории отдельным проходом рисуются линии GL_LINES, а поверх них рисуются сами яркие point-частицы.',
      },
      {
        title: 'Рендеринг',
        text: 'Используется additive blending: цвет искры прибавляется к фону, поэтому центр выглядит ярким и светящимся. Форма искры процедурная: ядро плюс несколько тонких лучей.',
      },
    ],
  },
  smoke: {
    sections: [
      {
        title: 'Из чего состоит',
        text: 'Дым сделан из больших полупрозрачных мягких частиц. У каждой частицы есть размер от маленького к большому, серый цвет, альфа-прозрачность, время жизни и поворот.',
      },
      {
        title: 'Эмиттер',
        text: 'Частицы рождаются снизу в небольшой области. Это имитирует источник дыма: костёр, трубу или место горения.',
      },
      {
        title: 'Как движется',
        text: 'Клубы медленно поднимаются вверх, расширяются, закручиваются синусоидальным смещением и постепенно растворяются. Прозрачность максимальна в середине жизни частицы.',
      },
      {
        title: 'Рендеринг',
        text: 'Используется alpha blending, потому что дым не должен светиться. Форма частицы создаётся в шейдере мягким кругом с шумом, поэтому края выглядят неровными.',
      },
    ],
  },
  snow: {
    sections: [
      {
        title: 'Из чего состоит',
        text: 'Снег состоит из множества мелких и крупных снежинок. Каждая частица имеет позицию, скорость падения, боковой дрейф, размер, прозрачность и вращение.',
      },
      {
        title: 'Эмиттер',
        text: 'Новые снежинки рождаются сверху экрана на широкой линии. Когда снежинка уходит вниз или за боковую границу, она появляется сверху заново.',
      },
      {
        title: 'Как движется',
        text: 'Основная скорость направлена вниз. Дополнительно добавлен плавный ветер через синус и косинус, поэтому частицы не падают строго вертикально.',
      },
      {
        title: 'Рендеринг',
        text: 'Снежинка рисуется как point-sprite с процедурной формой: маленькое ядро и лучи. Для снега используется alpha blending, чтобы частицы мягко накладывались друг на друга.',
      },
    ],
  },
  steam: {
    sections: [
      {
        title: 'Из чего состоит',
        text: 'Пар состоит из мягких светлых полупрозрачных частиц. Частицы растут во время жизни, становятся менее плотными и исчезают.',
      },
      {
        title: 'Эмиттер',
        text: 'В сцене пять источников пара. Каждая частица закрепляется за своим источником streamX, поэтому видны отдельные струи.',
      },
      {
        title: 'Как движется',
        text: 'Пар поднимается вверх, расширяется и плавно изгибается. Для движения используется целевая синусоидальная траектория, медленный ветер и затухание скорости.',
      },
      {
        title: 'Рендеринг',
        text: 'Используется alpha blending. Частица пара вытянута и размыта процедурной формой в шейдере, чтобы не было жёстких круглых пятен.',
      },
    ],
  },
  firework: {
    sections: [
      {
        title: 'Из чего состоит',
        text: 'Фейерверк построен как каскадная система частиц: сначала летит ракета, затем при смерти ракеты создаётся много искр взрыва.',
      },
      {
        title: 'Sub-emitter',
        text: 'Взрыв работает как дочерний эмиттер: одна частица-ракета порождает десятки и сотни новых частиц. Некоторые микро-частицы могут создавать маленькие дополнительные вспышки.',
      },
      {
        title: 'Разнообразие',
        text: 'В коде есть несколько паттернов: кольцо, плотный взрыв, лучи, плакучие хвосты, каскадные и двойные взрывы. Цвет выбирается из разных палитр.',
      },
      {
        title: 'Рендеринг',
        text: 'Используется additive blending, потому что фейерверк — светящийся эффект. Частицы рисуются не квадратами, а процедурными вспышками и раскалёнными точками.',
      },
    ],
  },
  nebula: {
    sections: [
      {
        title: 'Из чего состоит',
        text: 'Туманность — дополнительный авторский эффект. Она состоит из светящихся газовых частиц, звёзд, ядра и спиральных рукавов.',
      },
      {
        title: 'Эмиттер',
        text: 'Частицы размещаются не случайно по всему экрану, а по спиральной схеме вокруг центра. Радиус, угол и номер рукава задают форму галактики.',
      },
      {
        title: 'Как движется',
        text: 'Частицы медленно вращаются вокруг центра, пульсируют и стремятся к целевой точке на спирали. Это создаёт ощущение живого облака газа.',
      },
      {
        title: 'Рендеринг',
        text: 'Используется additive blending. В шейдере частица туманности получает мягкое облако, кольца и спиральный рисунок без загрузки PNG-текстур.',
      },
    ],
  },
  optimize: {
    sections: [
      {
        title: 'Смысл опыта',
        text: 'Сравнивается одна и та же система из 5000 частиц. Слева обычный вариант: каждая частица рисуется отдельным draw call. Справа instancing: все частицы рисуются одним вызовом.',
      },
      {
        title: 'Почему FPS может совпадать',
        text: 'FPS часто ограничивается монитором, VSync и браузером. Поэтому главный показатель в анализе — не только FPS, а ещё время кадра в миллисекундах и число draw calls.',
      },
      {
        title: 'Что доказывает график',
        text: 'Столбцы показывают draw calls и среднее время кадра. Линейные графики ниже показывают изменение FPS и ms/кадр во время замера ДО и ПОСЛЕ.',
      },
    ],
  },
};

// Реестр эффектов: по строковому id получаем объект с init/update/render-логикой.
const effects = {

  sparkler: sparklerEffect,
  smoke: smokeEffect,
  snow: snowEffect,
  steam: steamEffect,
  firework: fireworkEffect,
  nebula: nebulaEffect,
  optimize: optimizeEffect,
};

// Текущий выбранный эффект. render() каждый кадр вызывает именно его update/render.
let activeEffect = sparklerEffect;

// Центральная функция переключения: вызывается кнопками, клавишами 1–7 и стартом программы.
function setActiveEffect(effectId) {
  activeEffect = effects[effectId];

  // Включаем специальный CSS-режим только для экрана 7.
  // На экране 7 нужен график FPS, поэтому canvas сцены становится чуть ниже.
  // На остальных эффектах график скрыт, чтобы сама работа занимала почти весь экран.
  document.body.classList.toggle('optimize-mode', effectId === 'optimize');
  syncOptimizationInfoCard(false);
  syncOptimizationControls(effectId === 'optimize');
  resetFpsCounters();

  activeEffect.init();

  effectNameElement.textContent = activeEffect.name;
  // Описание теперь снова показывается справа под статистикой.
  // Если преподаватель попросит убрать вводную информацию, можно скрыть #effectDescription в style.css.
  if (effectDescriptionElement) {
    effectDescriptionElement.textContent = activeEffect.description;
  }
  updateEffectReferenceCard(effectId);
  blendInfoElement.textContent = getBlendLabel(activeEffect.blend);
  blendInfoElement.title = getBlendTitle(activeEffect.blend);

  // Навешиваем обработчик на каждую кнопку интерфейса.
for (const button of buttons) {
    button.classList.toggle('active', button.dataset.effect === effectId);
  }

  if (effectId !== 'optimize') {
    drawFpsGraph(
      [],
      [],
      [],
      [],
      'График FPS используется на экране 7: оптимизация через instancing'
    );
  }
}

for (const button of buttons) {
  button.addEventListener('click', () => {
    setActiveEffect(button.dataset.effect);
  });
}

// Горячие клавиши 1–7: удобны на защите, чтобы быстро переключать эффекты.
window.addEventListener('keydown', (event) => {
  const map = {
    1: 'sparkler',
    2: 'smoke',
    3: 'snow',
    4: 'steam',
    5: 'firework',
    6: 'nebula',
    7: 'optimize',
  };

  if (map[event.key]) {
    setActiveEffect(map[event.key]);
  }
});



/* =========================================================
   18. GPU BUFFER FILL FOR POINT EFFECTS
   ========================================================= */

// Собирает все живые CPU-частицы в TypedArray и отправляет их в GPU-буферы.
function fillParticleBuffers() {
  let count = 0;

  for (const p of particles) {
    if (!isRenderableParticle(p)) {
      continue;
    }

    if (count >= MAX_PARTICLES) {
      break;
    }

    positionData[count * 2 + 0] = p.x;
    positionData[count * 2 + 1] = p.y;

    colorData[count * 4 + 0] = clamp(p.r, 0, 2.5);
    colorData[count * 4 + 1] = clamp(p.g, 0, 2.5);
    colorData[count * 4 + 2] = clamp(p.b, 0, 2.5);
    colorData[count * 4 + 3] = clamp(p.a, 0, 1);

    sizeData[count] = clamp(p.size, 0.1, 360);
    shapeData[count] = p.shape;
    rotationData[count] = p.rotation;

    count++;
  }

  gl.bindVertexArray(vao);

  gl.bindBuffer(gl.ARRAY_BUFFER, positionBuffer);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    positionData.subarray(0, count * 2),
    gl.DYNAMIC_DRAW
  );

  gl.bindBuffer(gl.ARRAY_BUFFER, colorBuffer);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    colorData.subarray(0, count * 4),
    gl.DYNAMIC_DRAW
  );

  gl.bindBuffer(gl.ARRAY_BUFFER, sizeBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, sizeData.subarray(0, count), gl.DYNAMIC_DRAW);

  gl.bindBuffer(gl.ARRAY_BUFFER, shapeBuffer);
  gl.bufferData(gl.ARRAY_BUFFER, shapeData.subarray(0, count), gl.DYNAMIC_DRAW);

  gl.bindBuffer(gl.ARRAY_BUFFER, rotationBuffer);
  gl.bufferData(
    gl.ARRAY_BUFFER,
    rotationData.subarray(0, count),
    gl.DYNAMIC_DRAW
  );

  gl.bindVertexArray(null);

  return count;
}



/* =========================================================
   19. RESIZE
   ========================================================= */

// Подгоняет физический размер canvas под CSS и devicePixelRatio, чтобы изображение было чётким.
function resizeCanvasToDisplaySize() {
  /*
    Подгоняем внутренний размер canvas под фактический размер на странице.

    Важно:
    - внешний размер задаётся в style.css;
    - внутренний размер нужен WebGL, чтобы картинка не была размытой;
    - менять размер рабочей области удобнее в CSS: #glcanvas и #fpsGraphCanvas.
  */
  const dpr = window.devicePixelRatio || 1;

  const canvasWidth = Math.max(1, Math.floor(canvas.clientWidth * dpr));
  const canvasHeight = Math.max(1, Math.floor(canvas.clientHeight * dpr));

  if (canvas.width !== canvasWidth || canvas.height !== canvasHeight) {
    canvas.width = canvasWidth;
    canvas.height = canvasHeight;
  }

  const graphWidth = Math.max(1, Math.floor(graphCanvas.clientWidth * dpr));
  const graphHeight = Math.max(1, Math.floor(graphCanvas.clientHeight * dpr));

  if (graphCanvas.width !== graphWidth || graphCanvas.height !== graphHeight) {
    graphCanvas.width = graphWidth;
    graphCanvas.height = graphHeight;
  }
}




/* =========================================================
   20. FPS И ОГРАНИЧЕНИЕ ЧАСТОТЫ КАДРОВ
   ========================================================= */

/*
  Почему FPS может быть стабильным:
  - requestAnimationFrame обычно синхронизируется с частотой обновления экрана;
  - если монитор/браузер работают на 60 Гц, native почти всегда будет около 60 FPS;
  - если выбран лимит 30 FPS, код намеренно пропускает лишние кадры;
  - поэтому в оптимизации главный показатель не только FPS, а ms/кадр и draw calls.

  Важно: JavaScript не может заставить монитор 60 Гц физически показать 120 FPS.
  Режим 120 FPS будет виден только на экране/браузере, которые реально отдают 120+ кадров.
*/

// 0 = native; 30/60/120 = искусственный верхний лимит через пропуск кадров.
let targetFps = 0;
let lastPresentedNow = 0;

// Текст для строки статуса: показывает выбранный режим FPS.
function getTargetFpsLabel() {
  return targetFps > 0 ? `${targetFps} FPS` : 'максимум браузера/монитора';
}

// Возвращает true, если выбран лимит FPS и текущий кадр нужно пропустить.
function shouldSkipFrame(now) {
  if (targetFps <= 0 || lastPresentedNow === 0) {
    return false;
  }

  const minFrameMs = 1000 / targetFps;

  // Небольшой запас 0.5 мс уменьшает дрожание при попадании ровно в границу кадра.
  return now - lastPresentedNow < minFrameMs - 0.5;
}

if (fpsModeSelect) {
  fpsModeSelect.addEventListener('change', () => {
    targetFps = Number(fpsModeSelect.value);
    lastPresentedNow = 0;
    lastTime = 0;
    resetFpsCounters();
  });
}

if (restartBenchmarkButton) {
  restartBenchmarkButton.addEventListener('click', () => {
    if (activeEffect && activeEffect.id === 'optimize') {
      activeEffect.init();
    } else {
      setActiveEffect('optimize');
    }
  });
}



/* =========================================================
   21. FPS
   ========================================================= */

let fpsTimeAccumulator = 0;
let fpsFrameCounter = 0;
let currentFps = 0;

let liveFpsLastNow = 0;
let liveFpsSmoothed = 0;

// Сбрасывает счётчики при переключении эффекта или лимита FPS, чтобы старые значения не мешали.
function resetFpsCounters() {
  fpsTimeAccumulator = 0;
  fpsFrameCounter = 0;
  currentFps = 0;
  liveFpsLastNow = 0;
  liveFpsSmoothed = 0;

  if (fpsCounterElement) {
    fpsCounterElement.textContent = '0';
  }

  if (liveFpsCounterElement) {
    liveFpsCounterElement.textContent = '0';
  }
}

// Обновляет два счётчика: стабильный FPS за полсекунды и Live FPS с плавным сглаживанием.
function updateFps(realDt, nowMs) {
  // FPS считаем по реальному времени между показанными кадрами.
  // Физику частиц ниже всё равно ограничиваем отдельно, чтобы при лаге частицы не прыгали.
  fpsTimeAccumulator += realDt;
  fpsFrameCounter++;

  if (fpsTimeAccumulator >= 0.5) {
    currentFps = Math.round(fpsFrameCounter / fpsTimeAccumulator);
    fpsFrameCounter = 0;
    fpsTimeAccumulator = 0;

    fpsCounterElement.textContent = `${currentFps}`;
  }

  if (liveFpsLastNow > 0) {
    const frameMs = nowMs - liveFpsLastNow;

    if (frameMs > 0) {
      const instantFps = 1000 / frameMs;

      if (liveFpsSmoothed === 0) {
        liveFpsSmoothed = instantFps;
      } else {
        liveFpsSmoothed = liveFpsSmoothed * 0.82 + instantFps * 0.18;
      }

      if (liveFpsCounterElement) {
        liveFpsCounterElement.textContent = `${Math.round(liveFpsSmoothed)}`;
      }
    }
  }

  liveFpsLastNow = nowMs;
}

/* =========================================================
   22. RENDER LOOP
   ========================================================= */

let lastTime = 0;

// Главный цикл программы. Его запускает requestAnimationFrame, и он сам планирует следующий кадр.
function render(now) {
  // Управляемый лимит FPS. Если выбран 60 или 30 FPS, лишние кадры пропускаются.
  // Это помогает на защите показать разные режимы частоты кадров, не меняя саму систему частиц.
  if (shouldSkipFrame(now)) {
    // Запуск бесконечного render-loop: браузер будет вызывать render перед каждым кадром.
requestAnimationFrame(render);
    return;
  }

  lastPresentedNow = now;

  const time = now * 0.001;

  if (lastTime === 0) {
    lastTime = time;
  }

  const realDt = time - lastTime;
  lastTime = time;

  const simulationDt = clamp(realDt, 0.0, 0.033);

  updateFps(realDt, now);
  resizeCanvasToDisplaySize();

  if (activeEffect.customRender) {
    activeEffect.update(simulationDt, time, currentFps);

    const benchmarkStart = performance.now();

    activeEffect.render();

    const benchmarkEnd = performance.now();
    activeEffect.lastMeasuredFrameMs = benchmarkEnd - benchmarkStart;

    particleCountElement.textContent = `${OPT_COUNT}`;
    screenInfoElement.textContent = `${activeEffect.getStatusText()} | FPS: ${getTargetFpsLabel()}`;

    requestAnimationFrame(render);
    return;
  }

  activeEffect.update(simulationDt, time);

  const count = fillParticleBuffers();

  particleCountElement.textContent = `${count}`;
  screenInfoElement.textContent = `Клавиши: 1–7 | FPS: ${getTargetFpsLabel()}`;

  gl.viewport(0, 0, canvas.width, canvas.height);

  const clear = activeEffect.clearColor;
  gl.clearColor(clear[0], clear[1], clear[2], clear[3]);
  gl.clear(gl.COLOR_BUFFER_BIT);

  gl.disable(gl.DEPTH_TEST);

  gl.enable(gl.BLEND);

  if (activeEffect.blend === 'additive') {
    gl.blendFunc(gl.SRC_ALPHA, gl.ONE);
  } else {
    gl.blendFunc(gl.SRC_ALPHA, gl.ONE_MINUS_SRC_ALPHA);
  }

  // У бенгальского огня теперь есть отдельный проход отрисовки следов искр.
  // Сначала рисуем тонкие линии-хвосты, потом поверх них — яркие point-искры.
  if (activeEffect.id === 'sparkler') {
    renderSparklerTrails();
  }

  gl.useProgram(particleProgram);

  gl.bindVertexArray(vao);
  gl.drawArrays(gl.POINTS, 0, count);
  gl.bindVertexArray(null);

  requestAnimationFrame(render);
}


/* =========================================================
   23. START
   ========================================================= */

// Стартовый эффект после загрузки страницы.
setActiveEffect('sparkler');
requestAnimationFrame(render);
