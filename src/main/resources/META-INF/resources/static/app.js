/* BrainDesk – client side helpers (HTMX config, icons, drag & drop, sketch pad) */
(function () {
  'use strict';

  // ------------------------------------------------------------------ HTMX
  document.addEventListener('DOMContentLoaded', function () {
    if (window.htmx) {
      // Swap error responses too (server sends toast markup + HX-Retarget)
      htmx.config.responseHandling = [
        { code: '204', swap: false },
        { code: '[23]..', swap: true },
        { code: '[45]..', swap: true, error: false },
      ];
    }
    init(document);
  });

  document.addEventListener('htmx:afterSettle', function (e) {
    init(e.target);
  });

  document.addEventListener('htmx:afterSwap', function (e) {
    if (e.target && e.target.id === 'toast-area') {
      clearTimeout(window.__toastTimer);
      window.__toastTimer = setTimeout(function () { e.target.innerHTML = ''; }, 7000);
    }
  });

  document.addEventListener('htmx:sendError', function () {
    showToast('Keine Verbindung', 'Der Server ist gerade nicht erreichbar. Bitte versuche es gleich noch einmal.');
  });

  function showToast(title, message) {
    var area = document.getElementById('toast-area');
    if (!area) return;
    var div = document.createElement('div');
    div.className = 'flex items-start gap-3 rounded-2xl bg-white shadow-xl ring-1 ring-rose-200 px-5 py-4 max-w-md';
    div.innerHTML = '<span class="mt-1 h-2.5 w-2.5 rounded-full bg-rose-500 shrink-0"></span><div><p class="font-semibold text-slate-900"></p><p class="text-sm text-slate-600"></p></div>';
    div.querySelector('p').textContent = title;
    div.querySelectorAll('p')[1].textContent = message;
    area.innerHTML = '';
    area.appendChild(div);
    setTimeout(function () { area.innerHTML = ''; }, 7000);
  }

  function init(root) {
    if (window.lucide) {
      window.lucide.createIcons();
    }
    root.querySelectorAll('[data-dropzone]').forEach(initDropzone);
    root.querySelectorAll('[data-sketchpad]').forEach(initSketchpad);
    root.querySelectorAll('textarea[data-autosize]').forEach(initAutosize);
    root.querySelectorAll('form[data-ai-overlay]').forEach(initAiOverlay);
    root.querySelectorAll('[data-scroll-latest]').forEach(function (el) {
      if (location.hash === '#latest') el.scrollIntoView({ behavior: 'smooth', block: 'center' });
    });
  }

  // ------------------------------------------------------------------ Ctrl+K -> search
  document.addEventListener('keydown', function (e) {
    if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
      var input = document.querySelector('[data-search-input]');
      if (input) {
        e.preventDefault();
        input.focus();
        input.select();
      }
    }
  });

  // ------------------------------------------------------------------ autosize textarea
  function initAutosize(el) {
    if (el.__autosize) return;
    el.__autosize = true;
    var resize = function () {
      el.style.height = 'auto';
      el.style.height = Math.min(el.scrollHeight + 2, 600) + 'px';
    };
    el.addEventListener('input', resize);
    resize();
  }

  // ------------------------------------------------------------------ drag & drop zone
  function initDropzone(zone) {
    if (zone.__dz) return;
    zone.__dz = true;
    var input = zone.querySelector('input[type=file]');
    var preview = zone.parentElement.querySelector('[data-preview]');
    if (!input) return;

    zone.addEventListener('click', function (e) {
      if (e.target !== input) input.click();
    });
    ['dragenter', 'dragover'].forEach(function (ev) {
      zone.addEventListener(ev, function (e) {
        e.preventDefault();
        zone.classList.add('dz-active');
      });
    });
    ['dragleave', 'drop'].forEach(function (ev) {
      zone.addEventListener(ev, function (e) {
        e.preventDefault();
        zone.classList.remove('dz-active');
      });
    });
    zone.addEventListener('drop', function (e) {
      var dt = new DataTransfer();
      Array.from(input.files).forEach(function (f) { dt.items.add(f); });
      Array.from(e.dataTransfer.files).forEach(function (f) { dt.items.add(f); });
      input.files = dt.files;
      render();
    });
    input.addEventListener('change', render);

    // paste screenshots directly (Ctrl+V) anywhere in the form
    var form = zone.closest('form');
    if (form && !form.__paste) {
      form.__paste = true;
      form.addEventListener('paste', function (e) {
        var files = Array.from((e.clipboardData || {}).files || []).filter(function (f) { return f.type.indexOf('image/') === 0; });
        if (!files.length) return;
        var dt = new DataTransfer();
        Array.from(input.files).forEach(function (f) { dt.items.add(f); });
        files.forEach(function (f, i) {
          var named = new File([f], 'screenshot-' + Date.now() + '-' + i + '.png', { type: f.type });
          dt.items.add(named);
        });
        input.files = dt.files;
        render();
      });
    }

    function render() {
      if (!preview) return;
      preview.innerHTML = '';
      Array.from(input.files).forEach(function (file, idx) {
        var item = document.createElement('div');
        item.className = 'relative group rounded-xl ring-1 ring-slate-200 bg-white overflow-hidden';
        if (file.type.indexOf('image/') === 0) {
          var img = document.createElement('img');
          img.className = 'h-24 w-32 object-cover';
          img.src = URL.createObjectURL(file);
          item.appendChild(img);
        } else {
          var box = document.createElement('div');
          box.className = 'h-24 w-32 flex items-center justify-center text-xs text-slate-500 p-2 text-center break-all';
          box.textContent = file.name;
          item.appendChild(box);
        }
        var rm = document.createElement('button');
        rm.type = 'button';
        rm.className = 'absolute top-1 right-1 rounded-full bg-white/90 shadow h-6 w-6 text-slate-600 hover:text-rose-600 text-sm leading-6';
        rm.textContent = '×';
        rm.title = 'Entfernen';
        rm.addEventListener('click', function (e) {
          e.stopPropagation();
          var dt = new DataTransfer();
          Array.from(input.files).forEach(function (f, i) { if (i !== idx) dt.items.add(f); });
          input.files = dt.files;
          render();
        });
        item.appendChild(rm);
        preview.appendChild(item);
      });
    }
  }

  // ------------------------------------------------------------------ sketch pad (<canvas>)
  function initSketchpad(wrapper) {
    if (wrapper.__sp) return;
    wrapper.__sp = true;
    var canvas = wrapper.querySelector('canvas');
    var hidden = wrapper.querySelector('input[type=file][name=sketch]');
    var emptyHint = wrapper.querySelector('[data-empty-hint]');
    var ctx = canvas.getContext('2d');
    var color = '#1e293b';
    var size = 4;
    var drawing = false;
    var strokes = [];
    var current = null;

    function resize() {
      var rect = canvas.getBoundingClientRect();
      var ratio = window.devicePixelRatio || 1;
      canvas.width = Math.round(rect.width * ratio);
      canvas.height = Math.round(rect.height * ratio);
      ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
      redraw();
    }

    function redraw() {
      var rect = canvas.getBoundingClientRect();
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, rect.width, rect.height);
      strokes.forEach(drawStroke);
      if (emptyHint) emptyHint.style.display = strokes.length ? 'none' : '';
    }

    function drawStroke(s) {
      ctx.strokeStyle = s.color;
      ctx.lineWidth = s.size;
      ctx.lineCap = 'round';
      ctx.lineJoin = 'round';
      ctx.beginPath();
      s.points.forEach(function (p, i) {
        if (i === 0) ctx.moveTo(p[0], p[1]); else ctx.lineTo(p[0], p[1]);
      });
      if (s.points.length === 1) ctx.lineTo(s.points[0][0] + 0.1, s.points[0][1] + 0.1);
      ctx.stroke();
    }

    function pos(e) {
      var rect = canvas.getBoundingClientRect();
      return [e.clientX - rect.left, e.clientY - rect.top];
    }

    canvas.addEventListener('pointerdown', function (e) {
      e.preventDefault();
      canvas.setPointerCapture(e.pointerId);
      drawing = true;
      current = { color: color, size: size, points: [pos(e)] };
      strokes.push(current);
      redraw();
    });
    canvas.addEventListener('pointermove', function (e) {
      if (!drawing) return;
      current.points.push(pos(e));
      drawStroke({ color: current.color, size: current.size, points: current.points.slice(-2) });
    });
    ['pointerup', 'pointercancel', 'pointerleave'].forEach(function (ev) {
      canvas.addEventListener(ev, function () {
        if (!drawing) return;
        drawing = false;
        sync();
      });
    });

    wrapper.querySelectorAll('[data-color]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        color = btn.getAttribute('data-color');
        wrapper.querySelectorAll('[data-color]').forEach(function (b) { b.classList.remove('ring-2', 'ring-offset-2', 'ring-indigo-500'); });
        btn.classList.add('ring-2', 'ring-offset-2', 'ring-indigo-500');
      });
    });
    wrapper.querySelectorAll('[data-size]').forEach(function (btn) {
      btn.addEventListener('click', function () {
        size = parseInt(btn.getAttribute('data-size'), 10);
        wrapper.querySelectorAll('[data-size]').forEach(function (b) { b.classList.remove('bg-slate-200'); });
        btn.classList.add('bg-slate-200');
      });
    });
    var undo = wrapper.querySelector('[data-undo]');
    if (undo) undo.addEventListener('click', function () { strokes.pop(); redraw(); sync(); });
    var clear = wrapper.querySelector('[data-clear]');
    if (clear) clear.addEventListener('click', function () { strokes = []; redraw(); sync(); });

    // Converts the drawing into a PNG file inside the hidden <input type=file name=sketch>
    function sync() {
      if (!hidden) return;
      if (!strokes.length) {
        hidden.value = '';
        return;
      }
      canvas.toBlob(function (blob) {
        var dt = new DataTransfer();
        dt.items.add(new File([blob], 'skizze.png', { type: 'image/png' }));
        hidden.files = dt.files;
      }, 'image/png');
    }

    window.addEventListener('resize', resize);
    resize();
  }

  // ------------------------------------------------------------------ AI overlay on submit
  function initAiOverlay(form) {
    if (form.__ai) return;
    form.__ai = true;
    form.addEventListener('submit', function () {
      var overlay = document.getElementById('ai-overlay');
      if (!overlay) return;
      overlay.classList.remove('hidden');
      overlay.classList.add('flex');
      var msgs = overlay.querySelectorAll('[data-ai-step]');
      var i = 0;
      setInterval(function () {
        msgs.forEach(function (m, idx) { m.style.opacity = idx <= i ? '1' : '0.35'; });
        i = Math.min(i + 1, msgs.length - 1);
      }, 1400);
    });
  }
})();
