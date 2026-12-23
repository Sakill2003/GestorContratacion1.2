// La extensión escucha solo mensajes del panel propio. No escucha window.postMessage.
if (window === top && location.origin === ORIGEN_IA_CNSC) {
  document.documentElement.setAttribute('data-cnsc-ia-equipo','');
  chrome.runtime.onMessage.addListener((mensaje, remitente, responder) => {
    if (remitente.id !== chrome.runtime.id ||
        remitente.url !== chrome.runtime.getURL('consulta.html') ||
        remitente.origin !== 'chrome-extension://' + chrome.runtime.id ||
        location.origin !== ORIGEN_IA_CNSC || window !== top) return;
    if (!['FICHA_4','PROPUESTA_4'].includes(mensaje?.tipo)) return;

    const paneles = document.querySelectorAll('[data-cnsc-ia="numeral-4"]');
    const consulta = paneles[0]?.querySelector('textarea[data-consulta]');
    const destino = paneles[0]?.querySelector('textarea[data-respuesta]');
    if (paneles.length !== 1 || !consulta?.readOnly || !consulta.value || consulta.value.length > 131072 ||
        !destino || destino.disabled || destino.readOnly || destino.value.trim()) {
      responder({error:'PENDIENTE'});
      return;
    }
    if (mensaje.tipo === 'FICHA_4') {
      responder({consulta:consulta.value});
      return;
    }

    // El enlace pudo cambiar de revisión o diligenciar la respuesta durante la espera.
    if (mensaje.consulta !== consulta.value || typeof mensaje.respuesta !== 'string' ||
        !mensaje.respuesta || mensaje.respuesta.length > 131072) {
      responder({error:'CAMBIO'});
      return;
    }
    destino.value = mensaje.respuesta;
    destino.dispatchEvent(new Event('input',{bubbles:true}));
    responder({recibida:true});
  });
}
