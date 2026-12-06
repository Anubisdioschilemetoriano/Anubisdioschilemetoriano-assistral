// ASSISTRAL · puente JS ↔ Kotlin (inyectado por la app, nunca tocamos tu HTML)
(function () {
  if (window.__ANUBIS_BRIDGE__) return;
  var seq = 0;
  var pending = {};

  function call(cmd, payload, scope) {
    return new Promise(function (resolve, reject) {
      var id = 'r' + (++seq);
      pending[id] = { resolve: resolve, reject: reject };
      var msg = JSON.stringify({ id: id, cmd: cmd, payload: payload || '', scope: scope || 'destructive' });
      if (window.AnubisNative && window.AnubisNative.postMessage) {
        window.AnubisNative.postMessage(msg);
      } else {
        reject(new Error('puente no disponible'));
      }
    });
  }

  window.addEventListener('message', function (e) {
    try {
      var d = typeof e.data === 'string' ? JSON.parse(e.data) : e.data;
      if (d && d.id && pending[d.id]) {
        pending[d.id].resolve(d);
        delete pending[d.id];
      } else if (d && d.token) {
        window.dispatchEvent(new CustomEvent('anubis-token', { detail: d }));
      }
    } catch (err) { }
  });

  window.AnubisBridge = {
    capabilities: function () { return call('capabilities'); },
    audit: function () { return call('audit_read'); },
    openFile: function () { return call('saf_open'); },
    hitl: function (scope) { return call('hitl_request', '', scope); },
    micStart: function () { return call('mic_start', '', 'write:mic'); },
    micStop: function () { return call('mic_stop'); },
    generate: function (prompt, onToken) {
      var p = call('llm_generate', prompt);
      var h = function (e) { onToken(e.detail.token); };
      window.addEventListener('anubis-token', h);
      return p;
    },
    // ---- MYTHOS FORGE · agente de código local (gratis, sin nube) ----
    forgeList: function () { return call('forge_list'); },
    forgeRead: function (path) { return call('forge_read', path, 'read:forge'); },
    forgeWrite: function (path, content) {
      return call('forge_write', JSON.stringify({ path: path, content: content }), 'write:forge:' + path);
    },
    forgeUndo: function () { return call('forge_undo', '', 'write:forge'); },
    forgeSystemPrompt: function () { return call('forge_system_prompt'); },
    forgeRun: function (jsonlOutput) { return call('forge_run', jsonlOutput, 'write:forge'); },
    onNativeEvent: function (fn) {
      window.addEventListener('AnubisEvent', function (e) { fn(e.data); });
    }
  };
  window.__ANUBIS_BRIDGE__ = true;
})();
