/* Condiviso da scansione.html e scansione-oro.html: si carica dopo il markup. */
const $ = id => document.getElementById(id);
/* Tutto quello che arriva dal registro passa di qui prima di finire in
   innerHTML: la coppia la scrive chi chiama POST /api/registro. */
const esc = s => String(s ?? '').replace(/[&<>"']/g, c =>
  ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const fmt = (v,d=2) => Number(v).toLocaleString('it-IT',{minimumFractionDigits:d,maximumFractionDigits:d});
const prz = v => Number(v).toLocaleString('it-IT',{maximumSignificantDigits:6});
const grande = v => Number(v).toLocaleString('it-IT',{maximumFractionDigits:0});
const data = s => s ? new Date(s).toLocaleDateString('it-IT',{day:'2-digit',month:'2-digit',year:'2-digit'}) : '—';
const oraData = s => s ? new Date(s).toLocaleString('it-IT',{day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'}) : '—';

/* Le etichette leggibili degli enum stanno qui e solo qui: il server manda i
   nomi, la pagina li traduce. Aggiungere un valore lato server senza toccare
   questa mappa mostra il nome grezzo, che e' brutto ma non sbagliato. */
const NOMI_CONTROLLI = {
  LIQUIDITA:'liquidità', TREND:'trend', BREAKOUT:'rottura',
  DISTANZA_DALLA_MEDIA:'distanza dalla media', PREZZO_ATTUALE:'prezzo di stamattina', AMPIEZZA_STOP:'ampiezza stop'
};

/* Ogni POST porta l'header che il server pretende: una pagina di un altro
   sito non puo' aggiungerlo senza un permesso che il server non da'. */
async function chiedi(url, opzioni = {}){
  const risposta = await fetch(url, {...opzioni, headers: {'X-Journal': '1', ...opzioni.headers}});
  if (!risposta.ok) {
    const corpo = await risposta.json().catch(() => ({}));
    throw new Error(corpo.errore || 'il server ha risposto ' + risposta.status);
  }
  return risposta.json();
}

async function conBottone(bottone, testoAtteso, lavoro){
  const originale = bottone.textContent;
  bottone.disabled = true; bottone.textContent = testoAtteso;
  try { await lavoro(); }
  finally { bottone.disabled = false; bottone.textContent = originale; }
}

/* ---------- scansione ---------- */
function rigaCandidato(c){
  const bocciati = c.controlli.filter(x => x.esito === 'BOCCIATO')
    .map(x => `${NOMI_CONTROLLI[x.controllo] || esc(x.controllo)} ${esc(x.valore)} (serve ${esc(x.soglia)})`);
  const classi = [c.tuttiSuperati ? 'idonea' : '', bocciati.length ? 'conMotivi' : ''].join(' ').trim();
  return `<tr class="${classi}">
    <td class="coppia">${esc(c.coppia)}</td>
    <td>${prz(c.quotazione.ultimo)}</td>
    <td>${grande(c.quotazione.controvalore24h)}</td>
    <td>${fmt(c.indicatori.rsi14,1)}</td>
    <td>${fmt(c.indicatori.distanzaDallaMedia,1)}%</td>
    <td>${prz(c.piano.stop)}<span class="sub">${c.piano.ampiezzaStop >= 0 ? fmt(c.piano.ampiezzaStop,1) + '% sotto' : 'sopra il prezzo'}</span></td>
    <td>${prz(c.piano.obiettivo)}<span class="sub">${fmt(c.piano.rapporto,2)} R</span></td>
    <td><span class="conteggio ${c.tuttiSuperati ? 'pieno' : ''}">${c.superati}/${c.totale}</span></td>
  </tr>` + (bocciati.length
    ? `<tr class="motivi ${c.tuttiSuperati ? 'idonea' : ''}"><td colspan="8">bocciati: ${bocciati.join(' · ')}</td></tr>`
    : '');
}

/* L'indirizzo lo dice la tabella (data-url): la stessa funzione serve la
   scansione crypto e quella dell'oro. */
const TAGLINE = $('aggiornato').textContent;
async function caricaScansione(){
  $('statoScansione').textContent = 'Carico la scansione…';
  $('tabellaScansione').hidden = true;
  try {
    const s = await chiedi($('tabellaScansione').dataset.url);
    const idonee = s.candidati.filter(c => c.tuttiSuperati).length;
    $('statoScansione').textContent =
      `${s.esaminate} coppie esaminate su ${s.inWatchlist} in watchlist, ${idonee} con tutti i controlli superati.`
      + (s.esaminate < s.inWatchlist ? ' Qualcuna non è stata valutata: controlla i log.' : '');
    $('aggiornato').textContent = s.candidati.length
      ? 'Candela chiusa del ' + data(s.candidati[0].indicatori.istanteUltimaCandela)
        + ' · scansione delle ' + oraData(s.istante).split(', ')[1]
      : TAGLINE;
    $('tabellaScansione').querySelector('tbody').innerHTML = s.candidati.map(rigaCandidato).join('');
    $('tabellaScansione').hidden = false;
  } catch (e) {
    $('statoScansione').textContent = 'Scansione non disponibile: ' + e.message;
  }
}
