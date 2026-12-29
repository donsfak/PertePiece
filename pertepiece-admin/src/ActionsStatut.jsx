import { Check, ClipboardList, FileCheck, FileX, RotateCcw } from 'lucide-react'
import { statutDe } from './statuts'

const ACTIONS = {
  EN_TRAITEMENT: { titre: 'Mettre en traitement', Icone: ClipboardList, couleurs: 'hover:bg-blue-50 hover:text-blue-600' },
  VALIDEE: { titre: 'Valider', Icone: FileCheck, couleurs: 'hover:bg-emerald-50 hover:text-emerald-600' },
  REJETEE: { titre: 'Rejeter', Icone: FileX, couleurs: 'hover:bg-red-50 hover:text-red-500' },
  RETROUVE: { titre: 'Marquer comme retrouvé', Icone: Check, couleurs: 'hover:bg-emerald-50 hover:text-emerald-600' }
}
const REPRENDRE = { ...ACTIONS.EN_TRAITEMENT, titre: 'Reprendre le traitement', Icone: RotateCcw }

const AVEC_TEXTE = 'flex items-center gap-2 px-4 py-2 rounded-xl border border-gray-200 dark:border-gray-600 font-medium text-sm text-gray-600 dark:text-gray-300'

// Un bouton par changement de statut possible depuis le statut actuel
export default function ActionsStatut({ statut, desactive, onChoisir, avecTexte = false }) {
  return statutDe(statut).suivants.map(suivant => {
    const reprise = suivant === 'EN_TRAITEMENT' && statut !== 'EN_ATTENTE'
    const { titre, Icone, couleurs } = reprise ? REPRENDRE : ACTIONS[suivant]
    return (
      <button
        key={suivant}
        onClick={() => onChoisir(suivant)}
        disabled={desactive}
        className={`transition-colors disabled:opacity-50 ${avecTexte ? AVEC_TEXTE : 'p-2 rounded-lg text-gray-400'} ${couleurs}`}
        title={avecTexte ? undefined : titre}
      >
        <Icone className="w-5 h-5" />
        {avecTexte && titre}
      </button>
    )
  })
}
