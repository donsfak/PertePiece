import { useEffect, useLayoutEffect, useRef } from 'react'
import { X } from 'lucide-react'
import ActionsStatut from './ActionsStatut'
import PhotoZoom from './PhotoZoom'
import { estCheminPhoto } from './photos'
import { statutDe } from './statuts'

function Info({ titre, children }) {
  return (
    <div>
      <dt className="text-xs font-medium text-gray-500 dark:text-gray-400">{titre}</dt>
      <dd className="mt-1 text-sm text-gray-900 dark:text-white break-words whitespace-pre-line">{children || '-'}</dd>
    </div>
  )
}

// Une déclaration en grand : photo, informations et actions de statut.
// `children` reçoit les notifications : affichées hors de la fenêtre, elles seraient cachées dessous.
export default function DetailDeclaration({
  declaration, typeDocument, declarant, formaterDate, lien, demanderLien, onNouveauLien,
  enCours, rejetOuvert, onChoisirStatut, onFermer, idOuverture, children
}) {
  const dialog = useRef(null)
  const statut = useRef(null)

  // useLayoutEffect : fermée avant de quitter la page, la fenêtre rend le focus
  useLayoutEffect(() => {
    const element = dialog.current
    element.showModal()
    return () => {
      element.close()
      // Le navigateur rend le focus au bouton d'origine, sauf si le tableau a été rechargé entre-temps
      document.getElementById(idOuverture)?.focus()
    }
  }, [idOuverture])

  // Le bouton d'action utilisé disparaît avec l'ancien statut : le focus passe au nouveau statut
  useEffect(() => {
    if (!rejetOuvert && !dialog.current.contains(document.activeElement)) statut.current.focus()
  }, [declaration.status, enCours, rejetOuvert])

  return (
    <dialog
      ref={dialog}
      aria-labelledby="titre-detail"
      onClose={() => {
        if (dialog.current && !dialog.current.open) onFermer()
      }}
      className="m-auto w-full max-w-5xl max-h-[80vh] overflow-y-auto bg-white dark:bg-gray-800 rounded-2xl shadow-2xl p-6 backdrop:bg-black/50"
    >
      <div className="flex items-start justify-between gap-4 mb-6">
        <div className="min-w-0">
          <h3 id="titre-detail" className="text-lg font-semibold text-gray-900 dark:text-white break-words">
            {typeDocument} de {declarant}
          </h3>
          <span ref={statut} tabIndex={-1} className={`badge mt-2 ${statutDe(declaration.status).badge}`}>
            {statutDe(declaration.status).libelle}
          </span>
        </div>
        <button
          type="button"
          onClick={onFermer}
          className="p-2 rounded-lg text-gray-400 hover:bg-gray-100 dark:hover:bg-gray-700 transition-colors"
          title="Fermer"
        >
          <X className="w-5 h-5" />
        </button>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {estCheminPhoto(declaration.image_url) ? (
          <PhotoZoom
            key={declaration.image_url}
            lien={lien}
            demanderLien={demanderLien}
            onNouveauLien={onNouveauLien}
          />
        ) : (
          <p className="text-sm text-gray-500 dark:text-gray-400">Aucune photo disponible pour cette déclaration.</p>
        )}

        <div className="min-w-0">
          <dl className="space-y-4">
            <Info titre="Type de pièce">{typeDocument}</Info>
            <Info titre="Date de l'incident">{formaterDate(declaration.incident_date)}</Info>
            <Info titre="Lieu de l'incident">{declaration.incident_location}</Info>
            <Info titre="Description">{declaration.description}</Info>
            {declaration.admin_comment?.trim() && <Info titre="Motif du rejet">{declaration.admin_comment}</Info>}
            <Info titre="Déclarée le">{formaterDate(declaration.created_at)}</Info>
            <Info titre="Référence">{declaration.id}</Info>
          </dl>

          <div className="flex flex-wrap gap-3 mt-6 pt-6 border-t border-gray-100 dark:border-gray-700">
            {statutDe(declaration.status).suivants.length > 0 ? (
              <ActionsStatut statut={declaration.status} desactive={enCours} onChoisir={onChoisirStatut} avecTexte />
            ) : (
              <p className="text-sm text-gray-500 dark:text-gray-400">Aucune action possible pour ce statut.</p>
            )}
          </div>
        </div>
      </div>
      {/* En dernier, pour ne pas prendre le focus à l'ouverture */}
      {children}
    </dialog>
  )
}
