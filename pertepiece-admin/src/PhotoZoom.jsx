import { useEffect, useEffectEvent, useLayoutEffect, useRef, useState } from 'react'
import { ImageOff, RefreshCw, ZoomIn, ZoomOut } from 'lucide-react'
import { creerRenouvellement } from './photos'
import { ZOOM_MAX, ZOOM_MIN, centrer, zoomApresTouche, zoomer } from './zoom'

const BOUTON = 'p-2 rounded-lg text-gray-600 dark:text-gray-300 hover:bg-gray-100 dark:hover:bg-gray-700 transition-colors disabled:opacity-50'

// Photo zoomable d'une déclaration. `lien` est partagé avec la miniature : s'il change, la photo est
// rechargée. `onNouveauLien` signale celui que « Réessayer » a obtenu, pour la miniature aussi.
// À monter avec key={chemin} : une autre photo repart de zéro.
export default function PhotoZoom({ lien, demanderLien, onNouveauLien }) {
  const zone = useRef(null)
  const [renouvellement] = useState(() => creerRenouvellement(demanderLien))
  const [photo, setPhoto] = useState({ lien, src: lien, etat: 'chargement' })
  const [zoom, setZoom] = useState(ZOOM_MIN)
  const avantZoom = useRef(null)
  const affichee = photo.etat === 'affichee'

  if (photo.lien !== lien) {
    setPhoto(photo.src === lien ? { ...photo, lien } : { lien, src: lien, etat: 'chargement' })
  }

  // Le défilement est lu avant le changement : ensuite, le navigateur l'a déjà limité à la nouvelle taille
  const changerZoom = (nouveau) => {
    const { scrollLeft, scrollTop } = zone.current
    avantZoom.current = { zoom, scrollLeft, scrollTop }
    setZoom(nouveau)
  }

  useLayoutEffect(() => {
    if (!avantZoom.current) return
    const { zoom: ancien, scrollLeft, scrollTop } = avantZoom.current
    const element = zone.current
    element.scrollLeft = centrer(scrollLeft, element.clientWidth, zoom / ancien)
    element.scrollTop = centrer(scrollTop, element.clientHeight, zoom / ancien)
  }, [zoom])

  const cliquerZoom = (nouveau) => {
    changerZoom(nouveau)
    // À une limite, le bouton utilisé se désactive et perdrait le focus
    if (nouveau === ZOOM_MIN || nouveau === ZOOM_MAX) zone.current.focus()
  }

  const demander = async () => {
    const nouveau = await renouvellement.reessayer()
    // Un lien arrivé d'ailleurs pendant l'attente reste prioritaire
    setPhoto(p => p.src ? p : { ...p, src: nouveau, etat: nouveau ? 'chargement' : 'echec' })
    if (nouveau) onNouveauLien(nouveau)
  }

  const demanderSiAbsent = useEffectEvent(() => {
    if (!lien) demander()
  })
  useEffect(() => {
    demanderSiAbsent()
  }, [lien])

  const reessayer = () => {
    zone.current.focus() // Le bouton disparaît pendant l'essai
    setPhoto(p => ({ ...p, src: null, etat: 'chargement' }))
    demander()
  }

  const apresEchec = async (src) => {
    const nouveau = await renouvellement.apresEchec()
    setPhoto(p => p.src === src ? { ...p, src: nouveau, etat: nouveau ? 'chargement' : 'echec' } : p)
  }

  const raccourci = (e) => {
    if (e.target !== zone.current || !affichee) return // Seulement quand la zone photo a le focus
    const nouveau = zoomApresTouche(zoom, e)
    if (nouveau === null) return
    e.preventDefault()
    changerZoom(nouveau)
  }

  return (
    <div>
      <div className="relative">
        {/* Les flèches font défiler la zone d'elles-mêmes quand elle a le focus */}
        <div
          ref={zone}
          tabIndex={0}
          role="region"
          aria-label="Photo de la déclaration"
          aria-describedby="aide-zoom"
          aria-busy={photo.etat === 'chargement'}
          onKeyDown={raccourci}
          className="h-[50vh] overflow-auto overscroll-contain rounded-xl bg-gray-100 dark:bg-gray-900 border border-gray-200 dark:border-gray-700 focus:outline-none focus-visible:ring-2 focus-visible:ring-primary-500 dark:focus-visible:ring-primary-300"
        >
          {photo.src && (
            <div style={{ width: `${zoom}%`, height: `${zoom}%` }}>
              <img
                key={photo.src}
                src={photo.src}
                alt="Photo jointe à la déclaration"
                className="block w-full h-full object-contain"
                onLoad={() => {
                  renouvellement.apresSucces()
                  setPhoto(p => ({ ...p, etat: 'affichee' }))
                }}
                onError={() => apresEchec(photo.src)}
              />
            </div>
          )}
        </div>

        {photo.etat === 'chargement' && (
          <div className="absolute inset-0 flex items-center justify-center pointer-events-none">
            <RefreshCw className="w-8 h-8 text-primary-500 dark:text-primary-300 animate-spin" />
          </div>
        )}
        {photo.etat === 'echec' && (
          <div role="alert" className="absolute inset-0 flex flex-col items-center justify-center gap-4 p-6 text-center">
            <ImageOff className="w-10 h-10 text-gray-400" />
            <p className="text-sm text-gray-600 dark:text-gray-300">
              La photo n'a pas pu être chargée. Vérifiez votre connexion puis réessayez.
            </p>
            <button
              type="button"
              onClick={reessayer}
              className="flex items-center gap-2 px-4 py-2 bg-primary-500 hover:bg-primary-600 text-white rounded-xl font-medium text-sm transition-colors"
            >
              <RefreshCw className="w-4 h-4" />
              Réessayer
            </button>
          </div>
        )}
      </div>

      <div className="mt-3 flex items-center gap-1">
        <button
          type="button"
          onClick={() => cliquerZoom(zoomer(zoom, -1))}
          disabled={!affichee || zoom === ZOOM_MIN}
          className={BOUTON}
          title="Réduire"
        >
          <ZoomOut className="w-5 h-5" />
        </button>
        <span className="w-14 text-center text-sm text-gray-600 dark:text-gray-300" aria-live="polite">{zoom} %</span>
        <button
          type="button"
          onClick={() => cliquerZoom(zoomer(zoom, 1))}
          disabled={!affichee || zoom === ZOOM_MAX}
          className={BOUTON}
          title="Agrandir"
        >
          <ZoomIn className="w-5 h-5" />
        </button>
        <button
          type="button"
          onClick={() => cliquerZoom(ZOOM_MIN)}
          disabled={!affichee || zoom === ZOOM_MIN}
          className={`${BOUTON} text-sm font-medium`}
        >
          Ajuster
        </button>
      </div>
      <p id="aide-zoom" className="mt-1 text-xs text-gray-500 dark:text-gray-400">
        Au clavier, sur la photo : + et - pour zoomer, 0 pour ajuster, flèches pour se déplacer.
      </p>
    </div>
  )
}
