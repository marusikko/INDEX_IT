const reduced = () => matchMedia('(prefers-reduced-motion: reduce)').matches;
export function reveal(start, el) {
  if (!start || !el || reduced()) return;
  const end = el.getBoundingClientRect();
  if (!end.width || !start.width) return;
  const dx = start.x - end.x + (start.width - end.width) / 2,
    dy = start.y - end.y + (start.height - end.height) / 2;
  el.animate(
    [{ transform: `translate(${dx}px,${dy}px) scale(${start.width / end.width})` }, { transform: 'none' }],
    { duration: 385, easing: 'cubic-bezier(.18,.82,.25,1)' },
  );
}
export function carousel(strip) {
  const cards = Array.from(strip.children);
  let frame;
  const position = () => {
    frame = 0;
    const center = strip.getBoundingClientRect().left + strip.clientWidth / 2;
    for (const card of cards) {
      const rect = card.getBoundingClientRect();
      const d = Math.min(1, Math.max(-1, (rect.x + rect.width / 2 - center) / rect.width));
      const poster = card.querySelector('.poster');
      poster.style.transform = `perspective(940px) rotateY(${-24 * d}deg) scale(${1 - Math.abs(d) * 0.16})`;
      card.style.opacity = 1 - 0.58 * Math.abs(d);
      if (Math.abs(d) < 0.5) {
        const src = poster.querySelector('img')?.src;
        strip.parentNode.style.setProperty('--art', src ? 'url("' + src + '")' : 'none');
      }
    }
  };
  strip.onscroll = () => {
    if (!frame) frame = requestAnimationFrame(position);
  };
  strip.onwheel = (ev) => {
    if (Math.abs(ev.deltaY) > Math.abs(ev.deltaX)) {
      ev.preventDefault();
      strip.scrollBy({ left: Math.sign(ev.deltaY) * cards[0].offsetWidth, behavior: 'smooth' });
    }
  };
  position();
}
export function paintZoom(canvas, undo) {
  const touch = new Map();
  let scale = 1,
    x = 0,
    y = 0,
    start;
  const fit = document.createElement('button');
  fit.textContent = document.documentElement.lang === 'ru' ? 'По размеру экрана' : 'Fit to screen';
  fit.className = 'fit';
  fit.hidden = true;
  canvas.parentNode.append(fit);
  function apply() {
    const maxX = ((scale - 1) * canvas.offsetWidth) / 2,
      maxY = ((scale - 1) * canvas.offsetHeight) / 2;
    x = Math.max(-maxX, Math.min(maxX, x));
    y = Math.max(-maxY, Math.min(maxY, y));
    canvas.style.transform = `translate(${x}px,${y}px) scale(${scale})`;
    fit.hidden = scale === 1;
  }
  fit.onclick = () => {
    canvas.style.transition = 'transform .24s';
    scale = 1;
    x = y = 0;
    apply();
  };
  function measurement() {
    const [a, b] = [...touch.values()];
    return {
      x: (a.clientX + b.clientX) / 2,
      y: (a.clientY + b.clientY) / 2,
      d: Math.max(1, Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY)),
    };
  }
  canvas.addEventListener(
    'pointerdown',
    (ev) => {
      canvas.style.transition = 'none';
      canvas.setPointerCapture(ev.pointerId);
      touch.set(ev.pointerId, ev);
      if (touch.size > 1 || start) {
        ev.stopImmediatePropagation();
        if (!start) {
          undo();
          start = { ...measurement(), scale, tx: x, ty: y };
        }
      }
    },
    true,
  );
  canvas.addEventListener(
    'pointermove',
    (ev) => {
      if (!touch.has(ev.pointerId)) return;
      touch.set(ev.pointerId, ev);
      if (!start) return;
      ev.stopImmediatePropagation();
      if (touch.size < 2) return;
      const now = measurement();
      scale = Math.min(6, Math.max(1, (start.scale * now.d) / start.d));
      x = start.tx + now.x - start.x;
      y = start.ty + now.y - start.y;
      apply();
    },
    true,
  );
  for (const type of ['pointercancel', 'pointerup'])
    canvas.addEventListener(
      type,
      (ev) => {
        touch.delete(ev.pointerId);
        if (!touch.size) start = null;
      },
      true,
    );
  canvas.onwheel = (ev) => {
    ev.preventDefault();
    scale = Math.min(6, Math.max(1, scale * Math.exp(-ev.deltaY * 0.002)));
    apply();
  };
}
// The picker edits a temporary value until confirmation.
export function dateWheel(input, tick, translate) {
  const date = (input.value || new Date().toLocaleDateString('sv-SE')).split('-').map(Number).reverse();
  const locale = document.documentElement.lang;
  const format = new Intl.DateTimeFormat(locale, { month: 'long' });
  const box = document.createElement('dialog');
  box.className = 'wheel';
  box.innerHTML =
    '<div class="rollers"></div><div class="row"><button>' +
    translate('Cancel') +
    '</button><button class="primary">' +
    translate('Done') +
    '</button></div>';
  document.body.append(box);
  box.showModal();
  const wheels = [];
  function create(index, values) {
    const column = document.createElement('div');
    column.className = 'roller';
    box.firstChild.append(column);
    wheels.push(column);
    for (const n of values) {
      const option = document.createElement('button');
      option.textContent = index === 1 ? format.format(new Date(2000, n - 1, 1)) : String(n).padStart(2, '0');
      option.onclick = () => column.scrollTo({ top: values.indexOf(n) * 44, behavior: 'smooth' });
      column.append(option);
    }
    column.scrollTop = values.indexOf(date[index]) * 44;
    column.onscroll = () => {
      const v = values[Math.max(0, Math.min(values.length - 1, Math.round(column.scrollTop / 44)))];
      if (v === date[index]) return;
      date[index] = v;
      tick();
      if (index > 0) adjust();
    };
  }
  function adjust() {
    const max = new Date(date[2], date[1], 0).getDate();
    for (let i = 28; i < 31; i++) wheels[0].children[i].hidden = i >= max;
    if (date[0] > max) {
      date[0] = max;
      wheels[0].scrollTop = (max - 1) * 44;
    }
  }
  const years = Math.min(1900, date[2]),
    end = Math.max(date[2], new Date().getFullYear() + 20);
  create(
    0,
    Array.from({ length: 31 }, (_, i) => i + 1),
  );
  create(
    1,
    Array.from({ length: 12 }, (_, i) => i + 1),
  );
  create(
    2,
    Array.from({ length: end - years + 1 }, (_, i) => years + i),
  );
  adjust();
  box.lastChild.firstChild.onclick = () => box.close();
  box.lastChild.lastChild.onclick = () => {
    adjust();
    input.value = [
      String(date[2]).padStart(4, '0'),
      ...date
        .slice(0, 2)
        .reverse()
        .map((n) => String(n).padStart(2, '0')),
    ].join('-');
    input.dispatchEvent(new Event('change', { bubbles: true }));
    box.close();
  };
  box.onclose = () => box.remove();
  box.onclick = (e) => {
    if (e.target === box) box.close();
  };
}
