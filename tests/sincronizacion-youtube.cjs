const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const vm = require('node:vm');

for (const carpeta of ['src', 'windows/src']) {
  test(carpeta + ' conserva los envíos fallidos y excluye duplicados, pistas anteriores y coincidencias ambiguas', async () => {
    const codigo = fs.readFileSync(carpeta + '/youtube.js', 'utf8');
    const local = { tracks: ['anterior'], youtube_vinculada: 'PL', youtube_pendientes: [] };
    const origen = { youtube: { id: 'PL', entries: [{ id: 'presente' }] } };
    const library = ['anterior', 'presente', 'nueva', 'nueva'].map((youtube_id, i) => ({ path: String(i), youtube_id }));
    library.push({ path: 'archivo', title: 'Tema', artist: 'Grupo' });
    const envios = [];
    const contexto = vm.createContext({
      state: { playlists: [local] }, library, generacionYoutube: 1, LANG: 'es', saveState() {},
      async invoke(accion, datos) {
        if (accion === 'buscar_youtube_music') return ['a', 'b'].map(id => ({ ...library[4], id }));
        assert.equal(accion, 'anadir_a_youtube');
        envios.push(datos.videos.join());
        if (envios.length === 1) throw Error('sin conexión');
      },
    });
    vm.runInContext(codigo.slice(codigo.indexOf('function anadirPistaLocal'), codigo.indexOf('async function revisarListasYoutube')), contexto);
    for (const ruta of ['1', '2', '3', 'archivo']) contexto.anadirPistaLocal(local, ruta);
    await assert.rejects(contexto.enviarNovedadesYoutube(origen, 1), /sin conexión/);
    await contexto.enviarNovedadesYoutube(origen, 1);
    await contexto.enviarNovedadesYoutube(origen, 1);
    assert.deepEqual(envios, ['nueva', 'nueva']);
    assert.deepEqual(local.youtube_pendientes, ['archivo']);
  });
}
