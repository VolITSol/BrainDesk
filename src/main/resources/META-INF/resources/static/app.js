/* BrainDesk – client side helpers (HTMX config, icons, drag & drop, sketch pad) */
(function () {
  'use strict';

  // ------------------------------------------------------------------ i18n
  // Dictionary rendered by base.html (window.I18N = js.* keys of the current language, prefix stripped)
  function i18n(key) {
    var s = (window.I18N && window.I18N[key]) || key;
    for (var i = 1; i < arguments.length; i++) {
      s = s.split('{' + (i - 1) + '}').join(arguments[i]);
    }
    return s;
  }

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

  // Entra ID: HTMX requests are marked as JavaScript, so an expired session answers 499 instead of a redirect
  // to Microsoft (which a background request cannot follow) -> reload the page to sign in again.
  document.addEventListener('htmx:configRequest', function (e) {
    e.detail.headers['X-Requested-With'] = 'JavaScript';
  });

  document.addEventListener('htmx:beforeSwap', function (e) {
    if (e.detail.xhr && e.detail.xhr.status === 499) {
      e.detail.shouldSwap = false;
      window.location.reload();
    }
  });

  document.addEventListener('htmx:sendError', function () {
    showToast(i18n('offline.title'), i18n('offline.text'));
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
    root.querySelectorAll('form[data-request-form]').forEach(initRequestForm);
    root.querySelectorAll('[data-user-picker]').forEach(initUserPicker);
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
        rm.title = i18n('remove');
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

  // ------------------------------------------------------------------ service request forms
  // Category picker + structured form. Fields are named "rf.<key>"; on submit they are
  // serialized to JSON into the hidden #requestData input (validated again on the server).
  function initRequestForm(form) {
    if (form.__rf) return;
    form.__rf = true;
    var panels = Array.from(form.querySelectorAll('[data-category-form]'));
    var dataInput = form.querySelector('#requestData');
    var errorBox = form.querySelector('[data-form-error]');

    function current() {
      var c = form.querySelector('input[name=requestCategory]:checked');
      return c ? c.value : null;
    }

    function panelOf(cat) {
      return form.querySelector('[data-category-form="' + cat + '"]');
    }

    function setEnabled(container, on) {
      container.querySelectorAll('input, select, textarea').forEach(function (el) { el.disabled = !on; });
    }

    function conditionMet(panel, cond) {
      var eq = cond.indexOf('=');
      var key = eq < 0 ? cond : cond.slice(0, eq);
      var val = eq < 0 ? null : cond.slice(eq + 1);
      return Array.from(panel.querySelectorAll('[name="rf.' + key + '"]')).some(function (i) {
        if (i.type === 'checkbox' || i.type === 'radio') return i.checked && (val === null || i.value === val);
        return val === null ? !!i.value : i.value === val;
      });
    }

    function applyConditions(panel) {
      panel.querySelectorAll('[data-show-if]').forEach(function (wrap) {
        var ok = conditionMet(panel, wrap.getAttribute('data-show-if'));
        wrap.hidden = !ok;
        setEnabled(wrap, ok);
      });
    }

    function update(scroll) {
      var cat = current();
      panels.forEach(function (p) {
        var on = p.getAttribute('data-category-form') === cat;
        p.hidden = !on;
        setEnabled(p, on);
        if (on) {
          applyConditions(p);
          p.querySelectorAll('textarea[data-autosize]').forEach(function (t) { t.dispatchEvent(new Event('input')); });
          if (scroll) p.scrollIntoView({ behavior: 'smooth', block: 'start' });
        }
      });
      form.querySelectorAll('[data-after-category]').forEach(function (el) { el.hidden = !cat; });
      var hint = form.querySelector('[data-pick-hint]');
      if (hint) hint.hidden = !!cat;
      document.querySelectorAll('[data-show-for]').forEach(function (el) {
        var forWhat = el.getAttribute('data-show-for');
        el.hidden = forWhat === 'OTHER' ? cat !== 'OTHER' : cat === 'OTHER';
      });
      // texts that only apply to some categories (e.g. 2-stage approval for on-/offboarding)
      document.querySelectorAll('[data-cats]').forEach(function (el) {
        el.hidden = !cat || el.getAttribute('data-cats').split(' ').indexOf(cat) < 0;
      });
      document.querySelectorAll('[data-not-cats]').forEach(function (el) {
        el.hidden = !!cat && el.getAttribute('data-not-cats').split(' ').indexOf(cat) >= 0;
      });
    }

    function showError(msg) {
      if (!errorBox) return;
      errorBox.querySelector('span').textContent = msg;
      errorBox.hidden = false;
    }

    function prefill() {
      var cat = current();
      if (!cat || !dataInput || !dataInput.value) return;
      var data;
      try { data = JSON.parse(dataInput.value); } catch (e) { return; }
      var panel = panelOf(cat);
      if (!panel) return;
      Object.keys(data).forEach(function (key) {
        var v = data[key];
        panel.querySelectorAll('[name="rf.' + key + '"]').forEach(function (el) {
          if (el.type === 'checkbox') {
            el.checked = el.hasAttribute('data-multi') ? (Array.isArray(v) && v.indexOf(el.value) >= 0) : !!v;
          } else if (el.type === 'radio') {
            el.checked = el.value === v;
          } else {
            el.value = v;
          }
        });
      });
    }

    function collect(panel) {
      var data = {};
      panel.querySelectorAll('[name^="rf."]').forEach(function (el) {
        if (el.disabled) return;
        var key = el.name.slice(3);
        if (el.type === 'checkbox' && el.hasAttribute('data-multi')) {
          if (!data[key]) data[key] = [];
          if (el.checked) data[key].push(el.value);
        } else if (el.type === 'checkbox') {
          if (el.checked) data[key] = true;
        } else if (el.type === 'radio') {
          if (el.checked) data[key] = el.value;
        } else if (el.value.trim()) {
          data[key] = el.value.trim();
        }
      });
      Object.keys(data).forEach(function (k) { if (Array.isArray(data[k]) && !data[k].length) delete data[k]; });
      return data;
    }

    form.addEventListener('change', function (e) {
      if (e.target.name === 'requestCategory') {
        if (errorBox) errorBox.hidden = true;
        update(true);
      } else if (e.target.name && e.target.name.indexOf('rf.') === 0) {
        var cat = current();
        if (cat) applyConditions(panelOf(cat));
      }
    });

    form.addEventListener('submit', function (e) {
      var cat = current();
      if (!cat) {
        e.preventDefault();
        showError(i18n('form.pickCategory'));
        form.scrollIntoView({ behavior: 'smooth' });
        return;
      }
      var panel = panelOf(cat);
      var missing = Array.from(panel.querySelectorAll('[data-required-group]')).find(function (g) {
        return !g.closest('[hidden]') && !g.querySelector('input:checked');
      });
      if (missing) {
        e.preventDefault();
        showError(i18n('form.pickInGroup', missing.getAttribute('data-required-group')));
        missing.scrollIntoView({ behavior: 'smooth', block: 'center' });
        return;
      }
      if (!form.reportValidity()) {
        e.preventDefault();
        return;
      }
      if (dataInput) dataInput.value = cat === 'OTHER' ? '' : JSON.stringify(collect(panel));
    });

    update(false);
    prefill();
    update(false);
  }

  // ------------------------------------------------------------------ user picker (watchers)
  // Searchable multi select on top of a hidden <select multiple>, chips for the chosen people.
  function initUserPicker(root) {
    if (root.__up) return;
    root.__up = true;
    var select = root.querySelector('select');
    var search = root.querySelector('[data-search]');
    var list = root.querySelector('[data-list]');
    var chips = root.querySelector('[data-chips]');
    var options = Array.from(select.options);
    var active = 0;

    function avatar(text) {
      var s = document.createElement('span');
      s.className = 'grid h-6 w-6 shrink-0 place-items-center rounded-full bg-indigo-100 text-[10px] font-bold text-indigo-700';
      s.textContent = text;
      return s;
    }

    function renderChips() {
      chips.innerHTML = '';
      options.filter(function (o) { return o.selected; }).forEach(function (o) {
        var chip = document.createElement('span');
        chip.className = 'inline-flex items-center gap-1.5 rounded-full bg-indigo-50 py-0.5 pl-0.5 pr-1 text-sm text-indigo-900 ring-1 ring-indigo-200';
        chip.appendChild(avatar(o.getAttribute('data-initials')));
        chip.appendChild(document.createTextNode(o.textContent));
        var x = document.createElement('button');
        x.type = 'button';
        x.className = 'grid h-5 w-5 place-items-center rounded-full text-indigo-400 hover:bg-indigo-100 hover:text-indigo-700';
        x.setAttribute('aria-label', i18n('removePerson', o.textContent));
        x.textContent = '×';
        x.addEventListener('click', function () { o.selected = false; renderChips(); renderList(); });
        chip.appendChild(x);
        chips.appendChild(chip);
      });
    }

    function matches() {
      var q = search.value.trim().toLowerCase();
      return options.filter(function (o) {
        return !o.selected && (!q || o.textContent.toLowerCase().indexOf(q) >= 0
          || (o.getAttribute('data-sub') || '').toLowerCase().indexOf(q) >= 0);
      }).slice(0, 8);
    }

    function renderList() {
      if (document.activeElement !== search) { list.hidden = true; return; }
      var items = matches();
      list.innerHTML = '';
      if (!items.length) {
        var empty = document.createElement('li');
        empty.className = 'px-3 py-2 text-sm text-slate-400';
        empty.textContent = i18n('picker.noMatch');
        list.appendChild(empty);
      }
      active = Math.min(active, Math.max(items.length - 1, 0));
      items.forEach(function (o, i) {
        var li = document.createElement('li');
        li.className = 'flex cursor-pointer items-center gap-3 rounded-lg px-3 py-2 ' + (i === active ? 'bg-indigo-50' : 'hover:bg-slate-50');
        li.appendChild(avatar(o.getAttribute('data-initials')));
        var txt = document.createElement('span');
        txt.className = 'min-w-0';
        var n = document.createElement('span');
        n.className = 'block text-sm font-medium text-slate-900';
        n.textContent = o.textContent;
        var sub = document.createElement('span');
        sub.className = 'block truncate text-xs text-slate-500';
        sub.textContent = o.getAttribute('data-sub') || '';
        txt.appendChild(n);
        txt.appendChild(sub);
        li.appendChild(txt);
        li.addEventListener('mousedown', function (e) { e.preventDefault(); pick(o); });
        list.appendChild(li);
      });
      list.hidden = false;
    }

    function pick(o) {
      o.selected = true;
      search.value = '';
      active = 0;
      renderChips();
      renderList();
    }

    search.addEventListener('focus', renderList);
    search.addEventListener('input', function () { active = 0; renderList(); });
    search.addEventListener('blur', function () { list.hidden = true; });
    search.addEventListener('keydown', function (e) {
      var items = matches();
      if (e.key === 'Enter') {
        e.preventDefault(); // never submit the surrounding form from the search box
        if (items[active]) pick(items[active]);
      } else if (e.key === 'ArrowDown') {
        e.preventDefault();
        active = Math.min(active + 1, items.length - 1);
        renderList();
      } else if (e.key === 'ArrowUp') {
        e.preventDefault();
        active = Math.max(active - 1, 0);
        renderList();
      } else if (e.key === 'Backspace' && !search.value) {
        var chosen = options.filter(function (o) { return o.selected; });
        if (chosen.length) { chosen[chosen.length - 1].selected = false; renderChips(); renderList(); }
      } else if (e.key === 'Escape') {
        list.hidden = true;
      }
    });
    renderChips();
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
