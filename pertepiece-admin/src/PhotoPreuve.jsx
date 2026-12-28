import { useState } from 'react'
import { User } from 'lucide-react'
import { creerRenouvellement } from './photos'

// Photo d'une déclaration, ou l'icône par défaut si elle n'existe pas ou ne se charge pas
export default function PhotoPreuve({ lien, demanderLien }) {
  const [src, setSrc] = useState(lien)
  const [renouvellement] = useState(() => creerRenouvellement(demanderLien))

  if (!src) {
    return (
      <div className="w-10 h-10 bg-gray-100 rounded-full flex items-center justify-center">
        <User className="w-5 h-5 text-gray-400" />
      </div>
    )
  }
  return (
    <img
      src={src}
      alt="Preuve"
      loading="lazy"
      className="w-10 h-10 rounded-full object-cover border border-gray-200"
      onLoad={renouvellement.apresSucces}
      onError={async () => setSrc(await renouvellement.apresEchec())}
    />
  )
}
