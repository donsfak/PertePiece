import { Check, ClipboardList, FileCheck, FileX, RotateCcw } from 'lucide-react'
import { statutDe } from './statuts'

const ACTIONS = {
  EN_TRAITEMENT: { titre: 'Mettre en traitement', Icone: ClipboardList, couleurs: 'hover:bg-blue-50 hover:text-blue-600' },
  VALIDEE: { titre: 'Valider', Icone: FileCheck, couleurs: 'hover:bg-emerald-50 hover:text-emerald-600' },
  REJETEE: { titre: 'Rejeter', Icone: FileX, couleurs: 'hover:bg-red-50 hover:text-red-500' },
  RETROUVE: { titre: 'Marquer comme retrouvé', Icone: Check, couleurs: 'hover:bg-emerald-50 hover:text-emerald-600' }
}
const REPRENDRE = { ...ACTIONS.EN_TRAITEMENT, titre: 'Reprendre le traitement', Icone: RotateCcw }

// Un bouton par changement de statut possible depuis le statut actuel
export default function ActionsStatut({ statut, desactive, onChoisir }) {
  return statutDe(statut).suivants.map(suivant => {
    const reprise = suivant === 'EN_TRAITEMENT' && statut !== 'EN_ATTENTE'
    const { titre, Icone, couleurs } = reprise ? REPRENDRE : ACTIONS[suivant]
    return (
      <button
        key={suivant}
        onClick={() => onChoisir(suivant)}
        disabled={desactive}
        className={`p-2 rounded-lg text-gray-400 transition-colors disabled:opacity-50 ${couleurs}`}
        title={titre}
      >
        <Icone className="w-5 h-5" />
      </button>
    )
  })
}
