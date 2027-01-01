// Genera app/src/main/res/raw/mapa_paises.txt desde world-atlas (Natural Earth, dominio público).
const fs = require('fs')
// Uso, desde una carpeta vacía: npm install --ignore-scripts world-atlas@2.0.2 topojson-client@3 i18n-iso-countries@7
//      node <repo>/tools/generar-mapa.js <repo>/app/src/main/res/raw/mapa_paises.txt
const req = p => require(require.resolve(p, { paths: [process.cwd()] }))
const topo = req('world-atlas/countries-50m.json')
const { feature } = req('topojson-client')
const iso = req('i18n-iso-countries')
const extra = { 'Kosovo': 'XK' }   // Natural Earth no le asigna código numérico
const lineas = {}, sin = []
// Un contorno que cruza el antimeridiano (Rusia, Fiyi) se parte en dos para que no atraviese todo el mapa.
function recortar(pts, borde, mayor) {
  const dentro = q => mayor ? q[0] >= borde : q[0] <= borde, out = []
  pts.forEach((b, i) => {
    const a = pts[(i + pts.length - 1) % pts.length]
    if (dentro(a) !== dentro(b)) out.push([borde, Math.round(a[1] + (b[1] - a[1]) * (borde - a[0]) / (b[0] - a[0]))])
    if (dentro(b)) out.push(b)
  })
  return out
}
function partir(anillo) {
  let giro = 0
  const s = anillo.map((q, i) => {
    if (i) { const d = q[0] - anillo[i - 1][0]; if (d > 1800) giro -= 3600; else if (d < -1800) giro += 3600 }
    return [q[0] + giro, q[1]]
  })
  return [-3600, 0, 3600].map(k => recortar(recortar(s.map(q => [q[0] + k, q[1]]), 0, true), 3600, false))
}
for (const f of feature(topo, topo.objects.countries).features) {
  const cod = (f.id && iso.numericToAlpha2(String(f.id).padStart(3, '0'))) || extra[f.properties.name]
  if (cod === 'AQ') continue              // sin emisoras, y su contorno rodea el polo
  if (!cod) { sin.push(f.properties.name); continue }
  const polys = f.geometry.type === 'Polygon' ? [f.geometry.coordinates] : f.geometry.coordinates
  for (const p of polys) {
    const anillo = []                       // solo el contorno exterior
    for (const [lon, lat] of p[0]) {
      const x = Math.round((lon + 180) * 10), y = Math.round((90 - lat) * 10)
      const u = anillo[anillo.length - 1]
      if (!u || u[0] !== x || u[1] !== y) anillo.push([x, y])
    }
    for (const trozo of partir(anillo)) if (trozo.length >= 3) (lineas[cod] = lineas[cod] || []).push(trozo.map(q => q.join(',')).join(' '))
  }
}
const salida = Object.keys(lineas).sort().map(c => c + '|' + lineas[c].join(';')).join('\n') + '\n'
fs.writeFileSync(process.argv[2], salida)
console.log(Object.keys(lineas).length, 'países;', salida.length, 'bytes; sin código:', sin.join(', '))
