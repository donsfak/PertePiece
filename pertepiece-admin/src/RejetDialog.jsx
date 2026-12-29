import { useLayoutEffect, useRef, useState } from 'react'
import { MOTIF_MAX } from './statuts'

// Demande le motif d'un rejet. `onRejeter` renvoie un message d'erreur, ou null si le rejet est
// enregistré : en cas d'échec, la fenêtre reste ouverte et le motif saisi n'est pas perdu.
export default function RejetDialog({ description, onRejeter, onFermer }) {
  const dialog = useRef(null)
  const [motif, setMotif] = useState('')
  const [erreur, setErreur] = useState(null)
  const [envoi, setEnvoi] = useState(false)

  // useLayoutEffect : fermée avant de quitter la page, la fenêtre rend le focus au bouton d'origine
  useLayoutEffect(() => {
    const element = dialog.current
    element.showModal()
    return () => element.close()
  }, [])

  const envoyer = async (e) => {
    e.preventDefault()
    setEnvoi(true)
    setErreur(await onRejeter(motif))
    setEnvoi(false)
  }

  return (
    <dialog
      ref={dialog}
      aria-labelledby="titre-rejet"
      onCancel={(e) => {
        e.preventDefault()
        if (!envoi) onFermer()
      }}
      onClose={() => {
        const element = dialog.current
        if (!element || element.open) return
        // Le navigateur ferme malgré tout au deuxième Échap : on rouvre jusqu'à la réponse
        if (envoi) element.showModal()
        else onFermer()
      }}
      className="m-auto w-full max-w-md bg-white dark:bg-gray-800 rounded-2xl shadow-2xl p-6 backdrop:bg-black/50"
    >
      <form onSubmit={envoyer}>
        <h3 id="titre-rejet" className="text-lg font-semibold text-gray-900 dark:text-white">Rejeter la déclaration</h3>
        <p className="text-sm text-gray-500 dark:text-gray-400 mt-1 mb-6">{description}</p>

        <label htmlFor="motif" className="form-label">Motif du rejet</label>
        <textarea
          id="motif"
          value={motif}
          onChange={(e) => setMotif(e.target.value)}
          maxLength={MOTIF_MAX}
          rows={4}
          required
          autoFocus
          aria-describedby="aide-motif"
          className="form-input"
        />
        <p id="aide-motif" className="text-xs text-gray-500 dark:text-gray-400 mt-1">
          Le citoyen lira ce motif dans l'application. {motif.length}/{MOTIF_MAX}
        </p>
        {erreur && <p role="alert" className="text-sm text-red-600 dark:text-red-400 mt-3">{erreur}</p>}

        <div className="flex justify-end gap-3 mt-6">
          <button
            type="button"
            onClick={onFermer}
            disabled={envoi}
            className="px-4 py-2 rounded-xl font-medium text-sm text-gray-600 dark:text-gray-300 hover:bg-gray-100 dark:hover:bg-gray-700 transition-colors disabled:opacity-50"
          >
            Annuler
          </button>
          <button
            type="submit"
            disabled={envoi || !motif.trim()}
            className="px-4 py-2 bg-red-600 hover:bg-red-700 text-white rounded-xl font-medium text-sm transition-colors disabled:opacity-50"
          >
            {envoi ? 'Envoi...' : 'Rejeter'}
          </button>
        </div>
      </form>
    </dialog>
  )
}
