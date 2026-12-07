let usuario = null, deportes = [], parts = [], cuotaSel = null;
const $ = id => document.getElementById(id);
const h = s => String(s ?? '').replace(/[&<>"]/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]));
const S = n => 'S/ ' + Number(n).toFixed(2);
const minutos = t => { const [a, b] = (t || '0:0').split(':').map(Number); return a * 60 + b; };

async function api(ruta, datos) {
  const r = await fetch(ruta, datos ? { method: 'POST', body: new URLSearchParams(datos) } : {});
  const j = await r.json();
  if (!r.ok) throw new Error(j.error || 'Error del servidor');
  return j;
}

function mensaje(id, texto, error) {
  $(id).textContent = texto;
  $(id).className = 'msg' + (error ? ' error' : '');
}

// ---------- Navegación ----------
function ir(vista, extra) {
  ['reserva', 'mis', 'pagar', 'estado'].forEach(v => $('v-' + v).classList.toggle('oculto', v !== vista));
  document.querySelectorAll('.tab').forEach(b => b.classList.toggle('on', b.dataset.v === vista));
  if (vista === 'reserva') { $('rGrid').classList.remove('oculto'); $('rOk').classList.add('oculto'); }
  if (vista === 'mis') cargarMis();
  if (vista === 'pagar') cargarPagar();
  if (vista === 'estado') cargarEstado(extra);
}
document.querySelectorAll('.tab').forEach(b => b.onclick = () => ir(b.dataset.v));

// ---------- Login ----------
async function entrar() {
  try {
    usuario = await api('/api/login', { usuario: $('usuario').value, clave: $('clave').value });
    deportes = await api('/api/deportes');
    $('login').classList.add('oculto');
    $('menu').classList.remove('oculto');
    $('usr').classList.remove('oculto');
    $('saludo').textContent = usuario.nombre;
    $('fecha').min = new Date().toISOString().slice(0, 10);
    $('deporte').innerHTML = deportes.map(d => `<option value="${d.id}">${h(d.nombre)}</option>`).join('');
    cambiarDeporte();
    ir('reserva');
  } catch (e) { mensaje('msgLogin', e.message, true); }
}
$('btnLogin').onclick = entrar;
$('clave').onkeydown = e => { if (e.key === 'Enter') entrar(); };
$('btnSalir').onclick = () => location.reload();

// ---------- Nueva reserva ----------
function deporteActual() { return deportes.find(x => x.id == $('deporte').value); }

function cambiarDeporte() {
  $('cancha').innerHTML = deporteActual().canchas.map(c => `<option value="${c.id}">${h(c.nombre)}</option>`).join('');
  calcular();
}

function dibujarChips() {
  $('chips').innerHTML = `<span class="chip">${h(usuario.nombre)} (organizador)</span>` +
    parts.map((u, i) => `<span class="chip">${h(u)} <button class="x" data-i="${i}" aria-label="Quitar ${h(u)}">×</button></span>`).join('');
}
$('chips').onclick = e => {
  const b = e.target.closest('button');
  if (b) { parts.splice(Number(b.dataset.i), 1); dibujarChips(); calcular(); }
};
$('nuevoPart').onkeydown = e => {
  if (e.key !== 'Enter' && e.key !== ',') return;
  e.preventDefault();
  const u = e.target.value.trim().toLowerCase();
  if (u && !parts.includes(u)) { parts.push(u); dibujarChips(); calcular(); }
  e.target.value = '';
};

function calcular() {
  const d = deporteActual();
  const horas = (minutos($('fin').value) - minutos($('inicio').value)) / 60;
  const n = 1 + parts.length;
  $('rTarifa').textContent = S(d.tarifa) + ' por hora';
  $('rHoras').textContent = horas > 0 ? horas + (horas === 1 ? ' hora' : ' horas') : '-';
  $('rPart').textContent = n + ' (de ' + d.min + ' a ' + d.max + ')';
  $('rAyuda').textContent = d.nombre + ': mínimo ' + d.min + ' y máximo ' + d.max + ' participantes.';
  $('rMonto').textContent = horas > 0 ? S(d.tarifa * horas) : '-';
  $('rCuota').textContent = horas > 0 ? S(d.tarifa * horas / n) : '-';
  dibujarChips();
}
['inicio', 'fin'].forEach(id => $(id).oninput = calcular);
$('deporte').onchange = cambiarDeporte;

$('btnReservar').onclick = async () => {
  try {
    const r = await api('/api/reservar', {
      idUsuario: usuario.id, idCancha: $('cancha').value, fecha: $('fecha').value,
      inicio: $('inicio').value, fin: $('fin').value, participantes: parts.join(',')
    });
    parts = [];
    mensaje('msgReserva', '');
    $('rGrid').classList.add('oculto');
    $('rOk').classList.remove('oculto');
    $('rOk').innerHTML = `<h2>¡Reserva creada!</h2><p class="num">Nro ${r.idReserva}</p>
      <p>Monto total: <b>${S(r.monto)}</b> · ${r.participantes} participantes</p>
      <p>Cuota por persona: <b>${S(r.cuota)}</b></p>
      <button class="principal" onclick="ir('estado', ${r.idReserva})">Ver estado de pagos</button>`;
    calcular();
  } catch (e) { mensaje('msgReserva', e.message, true); }
};

// ---------- Mis reservas ----------
async function cargarMis() {
  try {
    const l = await api('/api/mis-reservas?idUsuario=' + usuario.id);
    $('misLista').innerHTML = l.length ? l.map(r => `<tr><td>Nro ${r.id}</td><td>${h(r.cancha)}</td>
      <td>${h(r.fecha)}, ${h(r.inicio)} a ${h(r.fin)}</td><td>${S(r.monto)}</td>
      <td>${r.pagadas} de ${r.total} pagadas</td>
      <td><span class="${r.estado === 'CONFIRMADA' ? 'ok' : 'pen'}">${r.estado}</span></td>
      <td><button class="mini" data-id="${r.id}">Ver estado</button></td></tr>`).join('')
      : '<tr><td colspan="7">Aún no tienes reservas</td></tr>';
  } catch (e) { mensaje('msgMis', e.message, true); }
}
$('misLista').onclick = e => {
  const b = e.target.closest('button');
  if (b) ir('estado', Number(b.dataset.id));
};

// ---------- Pagar cuota ----------
async function cargarPagar() {
  $('pagoForm').classList.add('oculto');
  mensaje('msgPagar', '');
  try {
    const l = await api('/api/cuotas?idUsuario=' + usuario.id);
    $('pagarLista').innerHTML = l.length ? l.map(c => `<tr><td>${h(c.nombre)}</td>
      <td>Reserva ${c.reserva} · ${h(c.cancha)}</td><td>${h(c.fecha)}</td><td>${S(c.monto)}</td>
      <td><button class="mini" data-id="${c.id}" data-info="${h(c.nombre)} · ${S(c.monto)}">Pagar</button></td></tr>`).join('')
      : '<tr><td colspan="5">No tienes cuotas pendientes</td></tr>';
  } catch (e) { mensaje('msgPagar', e.message, true); }
}
$('pagarLista').onclick = e => {
  const b = e.target.closest('button');
  if (!b) return;
  cuotaSel = b.dataset.id;
  $('pagoInfo').textContent = 'Pagando la cuota de ' + b.dataset.info;
  $('pagoForm').classList.remove('oculto');
  mensaje('msgPagar', '');
};
$('btnPagar').onclick = async () => {
  try {
    const r = await api('/api/pagar', {
      idUsuario: usuario.id, idCuota: cuotaSel, medio: $('medio').value, operacion: $('operacion').value
    });
    $('operacion').value = '';
    await cargarPagar();
    mensaje('msgPagar', r.confirmada ? 'Pago registrado. La reserva ' + r.idReserva + ' quedó CONFIRMADA.' : 'Pago registrado.', false);
  } catch (e) { mensaje('msgPagar', e.message, true); }
};

// ---------- Estado de pagos ----------
async function cargarEstado(id) {
  try {
    const l = await api('/api/mis-reservas?idUsuario=' + usuario.id);
    $('selReserva').innerHTML = l.map(r => `<option value="${r.id}">Reserva ${r.id} · ${h(r.fecha)}</option>`).join('');
    if (!l.length) { $('estadoDatos').classList.add('oculto'); mensaje('msgEstado', 'Aún no tienes reservas', true); return; }
    if (id) $('selReserva').value = id;
    verEstado();
  } catch (e) { mensaje('msgEstado', e.message, true); }
}
$('selReserva').onchange = () => verEstado();

async function verEstado() {
  try {
    const e = await api('/api/estado?idUsuario=' + usuario.id + '&idReserva=' + $('selReserva').value);
    const pct = e.total > 0 ? Math.round(e.recaudado * 100 / e.total) : 0;
    mensaje('msgEstado', '');
    $('estadoDatos').classList.remove('oculto');
    $('eTitulo').textContent = 'Reserva Nro ' + e.id + ' · ' + e.cancha + ' · ' + e.fecha + ', ' + e.inicio + ' a ' + e.fin;
    $('eEstado').textContent = 'Reserva ' + e.estado;
    $('eEstado').className = e.estado === 'CONFIRMADA' ? 'ok' : 'pen';
    $('ePagaron').textContent = e.pagaron;
    $('eFaltan').textContent = e.faltan;
    $('eRecaudado').textContent = S(e.recaudado);
    $('eFalta').textContent = S(e.falta);
    $('eBarra').style.width = pct + '%';
    $('ePct').textContent = pct + '% recaudado de ' + S(e.total);
    $('eFilas').innerHTML = e.cuotas.map(c => `<tr><td>${h(c.nombre)}</td><td>${S(c.monto)}</td>
      <td><span class="${c.estado === 'PAGADA' ? 'ok' : 'pen'}">${c.estado}</span></td>
      <td>${h(c.medio) || '-'}</td><td>${h(c.operacion) || '-'}</td><td>${h(c.fechaPago) || '-'}</td></tr>`).join('');
  } catch (er) { mensaje('msgEstado', er.message, true); }
}