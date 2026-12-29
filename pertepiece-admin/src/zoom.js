// Zoom de la photo, en pourcentage de l'image ajustée à sa zone

export const ZOOM_MIN = 100
export const ZOOM_MAX = 400
const PAS = 50

const TOUCHES = {
  '+': (zoom) => zoomer(zoom, 1),
  '=': (zoom) => zoomer(zoom, 1), // La touche « + » sans Maj
  '-': (zoom) => zoomer(zoom, -1),
  '0': () => ZOOM_MIN
}

// `sens` vaut 1 pour agrandir, -1 pour réduire
export const zoomer = (zoom, sens) => Math.min(ZOOM_MAX, Math.max(ZOOM_MIN, zoom + sens * PAS))

// Renvoie le nouveau zoom, ou null si la touche ne le concerne pas (Ctrl + zoome toute la page)
export function zoomApresTouche(zoom, { key, ctrlKey, metaKey, altKey }) {
  if (ctrlKey || metaKey || altKey || !Object.hasOwn(TOUCHES, key)) return null
  return TOUCHES[key](zoom)
}

// Défilement qui garde le même point de l'image au centre quand elle grandit de `rapport`
export const centrer = (defilement, visible, rapport) =>
  Math.max(0, (defilement + visible / 2) * rapport - visible / 2)
