import { useCallback, useEffect, useEffectEvent, useState, useMemo, useRef } from 'react'
import { supabase } from './supabaseClient'
import { accesSuivant, seDeconnecter, verifierAcces } from './acces'
import { PERIODE_RELECTURE_MS, avecDelai, creerOrdre, photosADemander } from './liste'
import { demanderLiens, supprimerCompte, supprimerDeclaration } from './photos'
import { changerStatutEtPhoto, statutDe } from './statuts'
import ActionsStatut from './ActionsStatut'
import DetailDeclaration from './DetailDeclaration'
import PhotoPreuve from './PhotoPreuve'
import RejetDialog from './RejetDialog'
import { jsPDF } from 'jspdf'
import autoTable from 'jspdf-autotable'
import { ajouterMention } from './mentionPdf'
import { MapContainer, TileLayer, Marker, Popup } from 'react-leaflet'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'
import { 
  LayoutDashboard, 
  Users, 
  FileText, 
  Settings, 
  Search, 
  Bell,
  Trash2,
  FileSearch,
  CheckCircle2,
  Clock,
  RefreshCw,
  ChevronDown,
  MapPin,
  TrendingUp,
  AlertCircle,
  Save,
  LogOut,
  X,
  User,
  Lock,
  Mail,
  Download,
  Sun,
  Moon,
  ShieldAlert
} from 'lucide-react'

// Fix Leaflet default marker icon issue
delete L.Icon.Default.prototype._getIconUrl
L.Icon.Default.mergeOptions({
  iconRetinaUrl: 'https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/images/marker-icon-2x.png',
  iconUrl: 'https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/images/marker-icon.png',
  shadowUrl: 'https://cdnjs.cloudflare.com/ajax/libs/leaflet/1.9.4/images/marker-shadow.png',
})

// Abidjan Municipalities Coordinates Dictionary
const ABIDJAN_COORDINATES = {
  'plateau': [5.3197, -4.0225],
  'cocody': [5.3485, -3.9878],
  'abobo': [5.4194, -4.0197],
  'yopougon': [5.3389, -4.0856],
  'marcory': [5.3003, -3.9897],
  'treichville': [5.2939, -4.0056],
  'adjamé': [5.3589, -4.0289],
  'adjame': [5.3589, -4.0289],
  'koumassi': [5.2897, -3.9558],
  'port-bouët': [5.2567, -3.9264],
  'port-bouet': [5.2567, -3.9264],
  'port bouët': [5.2567, -3.9264],
  'attécoubé': [5.3347, -4.0522],
  'attecoube': [5.3347, -4.0522],
  'bingerville': [5.3564, -3.8889],
  'anyama': [5.4956, -4.0511],
  'songon': [5.3206, -4.2667],
  'abidjan': [5.3600, -4.0083],
  'deux plateaux': [5.3439, -3.9889],
  'riviera': [5.3569, -3.9667],
  'zone 4': [5.3114, -3.9961],
}

// Default center: Abidjan
const ABIDJAN_CENTER = [5.3600, -4.0083]

// Function to get coordinates from location name
const getCoordinates = (locationName) => {
  if (!locationName) return null
  const normalized = locationName.toLowerCase().trim()
  
  // Direct match
  if (ABIDJAN_COORDINATES[normalized]) {
    return ABIDJAN_COORDINATES[normalized]
  }
  
  // Partial match - check if location contains a known municipality
  for (const [key, coords] of Object.entries(ABIDJAN_COORDINATES)) {
    if (normalized.includes(key) || key.includes(normalized)) {
      return coords
    }
  }
  
  return null
}

// Toast Component
function Toast({ message, type, onClose }) {
  useEffect(() => {
    // On lance le chrono pour 5 secondes (5000 ms)
    const timer = setTimeout(() => {
      onClose()
    }, 5000)

    // Nettoyage : Si l'utilisateur ferme manuellement avant les 5s, on annule le chrono
    return () => clearTimeout(timer)
  }, [onClose])

  return (
    <div className={`toast ${type === 'success' ? 'toast-success' : 'toast-error'} animate-fade-in-down`}>
      <div className="flex items-center gap-3">
        {type === 'success' ? (
          <CheckCircle2 className="w-5 h-5" />
        ) : (
          <AlertCircle className="w-5 h-5" />
        )}
        <span>{message}</span>
      </div>
      <button onClick={onClose} className="ml-4 hover:opacity-70">
        <X className="w-4 h-4" />
      </button>
    </div>
  )
}

// Card shared by the login and access denied screens
function AuthCard({ children }) {
  return (
    <div className="min-h-screen bg-linear-to-br from-primary-500 via-primary-600 to-primary-700 flex items-center justify-center p-4">
      <div className="w-full max-w-md">
        <div className="bg-white rounded-3xl shadow-2xl p-8 transition-all">
          {/* Logo */}
          <div className="text-center mb-8">
            <div className="w-20 h-20 bg-linear-to-br from-primary-500 to-primary-600 rounded-2xl flex items-center justify-center mx-auto shadow-lg shadow-primary-500/30 mb-4">
              <FileSearch className="w-10 h-10 text-white" />
            </div>
            <h1 className="text-2xl font-bold text-gray-900">PertePiece</h1>
            <p className="text-gray-500 mt-1">Administration</p>
          </div>
          {children}
        </div>
      </div>
    </div>
  )
}

// Shown to a signed-in account that is not an admin, or whose role could not be read
function AccessDenied({ email, unreadable, onRetry, onLogout }) {
  return (
    <AuthCard>
      <div className="mb-6 p-4 bg-red-50 border border-red-200 rounded-xl flex items-start gap-3 shadow-sm" role="alert">
        <div className="shrink-0 mt-0.5">
          <ShieldAlert className="w-5 h-5 text-red-600" />
        </div>
        <div className="flex-1 min-w-0">
          <p className="text-sm font-semibold text-red-800">{unreadable ? 'Vérification impossible' : 'Accès refusé'}</p>
          <p className="text-sm text-red-600 mt-1">
            {unreadable
              ? 'Vos droits n\'ont pas pu être vérifiés. Vérifiez votre connexion puis réessayez.'
              : 'Ce compte n\'est pas administrateur. Pour déclarer une perte, utilisez l\'application mobile.'}
          </p>
          <p className="text-xs text-red-600 mt-2 break-words">Connecté en tant que : {email}</p>
        </div>
      </div>
      <button
        type="button"
        onClick={onLogout}
        className="w-full py-3 bg-linear-to-r from-primary-500 to-primary-600 hover:from-primary-600 hover:to-primary-700 text-white rounded-xl font-semibold text-sm transition-all shadow-lg shadow-primary-500/30 hover:shadow-xl hover:shadow-primary-500/40 flex items-center justify-center gap-2"
      >
        <LogOut className="w-5 h-5" />
        Se déconnecter
      </button>
      <div className="mt-6 text-center">
        <button
          type="button"
          onClick={onRetry}
          className="text-sm text-primary-600 hover:text-primary-700 font-medium transition-colors"
        >
          Vérifier à nouveau
        </button>
      </div>
    </AuthCard>
  )
}

// Login Page Component
function LoginPage({ onLogin, isLoading }) {
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [localLoading, setLocalLoading] = useState(false)

  const handleSubmit = async (e) => {
    e.preventDefault()
    setError('')
    
    // Validation
    if (!email || !password) {
      setError('Veuillez remplir tous les champs')
      return
    }

    setLocalLoading(true)
    try {
      const result = await onLogin(email, password)
      
      if (result && result.error) {
        setError(result.error)
      }
    } catch (err) {
      console.error('Erreur inattendue à la connexion:', err)
      setError('Une erreur inattendue est survenue')
    } finally {
      setLocalLoading(false)
    }
  }

  const showLoading = isLoading || localLoading

  return (
    <AuthCard>
      {/* Error Popup */}
      {error && (
        <div className="mb-6 p-4 bg-red-50 border border-red-200 rounded-xl flex items-start gap-3 shadow-sm" role="alert">
          <div className="shrink-0 mt-0.5">
            <AlertCircle className="w-5 h-5 text-red-600" />
          </div>
          <div className="flex-1">
            <p className="text-sm font-semibold text-red-800">Erreur de connexion</p>
            <p className="text-sm text-red-600 mt-1">{error}</p>
          </div>
          <button 
            onClick={() => setError('')}
            className="shrink-0 text-red-400 hover:text-red-600 transition-colors"
            aria-label="Fermer"
          >
            <X className="w-5 h-5" />
          </button>
        </div>
      )}

      {/* Login Form */}
      <form onSubmit={handleSubmit} className="space-y-5">
        <div>
          <label className="block text-sm font-medium text-gray-700 mb-2">
            Adresse email
          </label>
          <div className="relative">
            <Mail className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-gray-400" />
            <input
              type="email"
              autoComplete="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              className={`w-full pl-12 pr-4 py-3 bg-gray-50 border rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-400 focus:bg-white transition-all ${error ? 'border-red-300 bg-red-50/30' : 'border-gray-200'}`}
              placeholder="admin@pertepiece.com"
            />
          </div>
        </div>

        <div>
          <label className="block text-sm font-medium text-gray-700 mb-2">
            Mot de passe
          </label>
          <div className="relative">
            <Lock className="absolute left-4 top-1/2 -translate-y-1/2 w-5 h-5 text-gray-400" />
            <input
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className={`w-full pl-12 pr-4 py-3 bg-gray-50 border rounded-xl text-sm focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-400 focus:bg-white transition-all ${error ? 'border-red-300 bg-red-50/30' : 'border-gray-200'}`}
              placeholder="••••••••"
            />
          </div>
        </div>

        <button
          type="submit"
          disabled={showLoading}
          className="w-full py-3 bg-linear-to-r from-primary-500 to-primary-600 hover:from-primary-600 hover:to-primary-700 text-white rounded-xl font-semibold text-sm transition-all shadow-lg shadow-primary-500/30 hover:shadow-xl hover:shadow-primary-500/40 disabled:opacity-50 disabled:cursor-not-allowed flex items-center justify-center gap-2"
        >
          {showLoading ? (
            <>
              <RefreshCw className="w-5 h-5 animate-spin" />
              Connexion...
            </>
          ) : (
            'Se connecter'
          )}
        </button>
      </form>

      {/* Footer */}
      <p className="text-center text-xs text-gray-400 mt-6">
        Accès réservé aux administrateurs
      </p>
    </AuthCard>
  )
}

function App() {
  // Auth state
  const [session, setSession] = useState(null)
  const [authLoading, setAuthLoading] = useState(true)
  const [access, setAccess] = useState(null)
  const [accessAttempt, setAccessAttempt] = useState(0)
  const namedUserId = useRef(null)
  
  const [declarations, setDeclarations] = useState([])
  const [liensPhotos, setLiensPhotos] = useState({})
  const [loading, setLoading] = useState(true)
  const [listError, setListError] = useState(false)
  const [readOrder] = useState(creerOrdre)
  const refreshFailed = useRef(false)
  const listShown = useRef(false)
  const [changingStatusId, setChangingStatusId] = useState(null)
  const [declarationToReject, setDeclarationToReject] = useState(null)
  const [openDeclarationId, setOpenDeclarationId] = useState(null)
  const [searchQuery, setSearchQuery] = useState('')
  const [activeTab, setActiveTab] = useState('dashboard')
  const [toast, setToast] = useState({ show: false, message: '', type: 'success' })
  
  // Audit History state
  const [archivedDeclarations, setArchivedDeclarations] = useState([])
  const [auditLoading, setAuditLoading] = useState(false)
  
  // Time State for the Clock
  const [currentTime, setCurrentTime] = useState(new Date())

  // Notification dropdown state
  const [showNotifications, setShowNotifications] = useState(false)
  const notificationRef = useRef(null)
  
  // Avatar dropdown state
  const [showAvatarMenu, setShowAvatarMenu] = useState(false)
  const avatarRef = useRef(null)
  
  // Settings state
  const [adminName, setAdminName] = useState('Admin')
  const [notificationEmail, setNotificationEmail] = useState('admin@pertepiece.com')
  
  // Dark mode state with localStorage persistence
  const [darkMode, setDarkMode] = useState(() => {
    if (typeof window !== 'undefined') {
      return localStorage.getItem('darkMode') === 'true'
    }
    return false
  })
  
  // Update clock every second
  useEffect(() => {
    const timer = setInterval(() => {
      setCurrentTime(new Date())
    }, 1000)
    return () => clearInterval(timer)
  }, [])

  // Apply dark mode class to html element
  useEffect(() => {
    if (darkMode) {
      document.documentElement.classList.add('dark')
    } else {
      document.documentElement.classList.remove('dark')
    }
    localStorage.setItem('darkMode', darkMode.toString())
  }, [darkMode])

  // Fetch archived declarations when audit tab becomes active
  useEffect(() => {
    if (activeTab === 'audit') {
      const fetchArchives = async () => {
        try {
          setAuditLoading(true)
          const { data, error } = await supabase
            .from('archives_declarations')
            .select('*')
            .order('deleted_at', { ascending: false })
          
          if (error) throw error
          setArchivedDeclarations(data || [])
        } catch (error) {
          console.error('Erreur chargement archives:', error.message)
        } finally {
          setAuditLoading(false)
        }
      }
      fetchArchives()
    }
  }, [activeTab])

  // Toggle dark mode
  const toggleDarkMode = () => {
    setDarkMode(prev => !prev)
  }

  // Close dropdowns when clicking outside
  useEffect(() => {
    const handleClickOutside = (event) => {
      if (notificationRef.current && !notificationRef.current.contains(event.target)) {
        setShowNotifications(false)
      }
      if (avatarRef.current && !avatarRef.current.contains(event.target)) {
        setShowAvatarMenu(false)
      }
    }
    document.addEventListener('mousedown', handleClickOutside)
    return () => document.removeEventListener('mousedown', handleClickOutside)
  }, [])

  // Check auth session on mount
  useEffect(() => {
    const initSession = async () => {
      const { data: { session } } = await supabase.auth.getSession()
      setSession(session)
      setAuthLoading(false)
    }

    initSession()

    const { data: { subscription } } = supabase.auth.onAuthStateChange((_event, session) => {
      setSession(session)
      if (!session) {
        setAccess(null) // The next sign-in must be checked from scratch
        setOpenDeclarationId(null)
        readOrder.perimer()
        listShown.current = false
      }
    })

    return () => subscription.unsubscribe()
  }, [readOrder])

  // Read the role of the signed-in account, again each time its session is renewed
  useEffect(() => {
    if (!session) return
    let outdated = false

    const checkAccess = async () => {
      const result = await verifierAcces(supabase, session.user.id)
      if (outdated) return
      setAccess(previous => accesSuivant(previous, result))
      // Only once per account: a later check must not overwrite a name being edited in the settings
      if (result.etat === 'admin' && namedUserId.current !== result.userId) {
        namedUserId.current = result.userId
        setAdminName(result.nom || 'Admin')
        setNotificationEmail(session.user.email)
      }
    }

    checkAccess()
    return () => { outdated = true }
  }, [session, accessAttempt])

  // An answer about a previous account never applies to the current one
  const currentAccess = access?.userId === session?.user?.id ? access?.etat : undefined
  const isAdmin = currentAccess === 'admin'

  // Show toast helper
  const showToast = (message, type = 'success') => {
    setToast(previous => ({ id: (previous.id ?? 0) + 1, show: true, message, type }))
  }

  // Stable, so that the clock's re-render every second does not restart the 5 s timer
  const closeToast = useCallback(() => setToast(previous => ({ ...previous, show: false })), [])

  // Looked up in the whole list: the search filter must not close the window
  const openDeclaration = declarations.find(d => d.id === openDeclarationId)
  if (openDeclarationId && !openDeclaration) {
    // Gone after a refresh (deleted by the citizen or another admin)
    setOpenDeclarationId(null)
    if (declarationToReject?.id === openDeclarationId) setDeclarationToReject(null)
    showToast('Cette déclaration n\'existe plus : elle a été supprimée entre-temps.', 'error')
  }

  // Login handler
  const handleLogin = async (email, password) => {
    try {
      const { data, error } = await supabase.auth.signInWithPassword({
        email,
        password
      })
      
      if (error) {
        console.error('Login error:', error)
        let errorMessage = 'Une erreur est survenue lors de la connexion'
        
        if (error.message === 'Invalid login credentials' || 
            error.message.includes('Invalid login credentials') ||
            error.status === 400) {
          errorMessage = 'Email ou mot de passe incorrect'
        } else if (error.message.includes('Email not confirmed')) {
          errorMessage = 'Veuillez confirmer votre email avant de vous connecter'
        } else if (error.message.includes('Network')) {
          errorMessage = 'Erreur réseau. Vérifiez votre connexion.'
        }
        
        return { error: errorMessage }
      }
      
      setSession(data.session)
      showToast('Connexion réussie', 'success')
      return { success: true }
    } catch (error) {
      console.error('Login catch error:', error)
      return { error: 'Email ou mot de passe incorrect (Erreur inattendue)' }
    }
  }

  // Logout handler
  const handleLogout = async () => {
    if (!window.confirm('Êtes-vous sûr de vouloir vous déconnecter ?')) return
    
    if (!await seDeconnecter(supabase)) {
      showToast('Déconnexion impossible : votre session est encore ouverte. Vérifiez votre connexion puis réessayez.', 'error')
      return
    }
    setSession(null)
    setAccess(null)
    setShowAvatarMenu(false)
    showToast('Déconnexion réussie', 'success')
  }

  // Format date simple
  const formatDateFR = (dateString) => {
    if (!dateString) return '-'
    const date = new Date(dateString)
    return date.toLocaleDateString('fr-FR', {
      day: '2-digit',
      month: '2-digit',
      year: 'numeric'
    })
  }

  const demanderLienPhoto = async (chemin) => (await demanderLiens(supabase, [chemin]))[chemin]

  const readDeclarations = async () => {
    const { data, error } = await avecDelai(supabase
      .from('declarations')
      .select(`
        *,
        profiles:user_id ( full_name )
      `)
      .order('incident_date', { ascending: false }))

    if (error) throw error
    return data || []
  }

  // Temporary links to private photos: the list stays usable without them.
  // Returns null if they could not be read.
  const readPhotoLinks = async (paths) => {
    try {
      return await avecDelai(demanderLiens(supabase, paths))
    } catch (error) {
      console.error('Erreur chargement photos:', error.message)
      return null
    }
  }

  const showList = (list) => {
    setDeclarations(list)
    setListError(false)
    refreshFailed.current = false
    listShown.current = true
  }

  // Fetch declarations
  const fetchDeclarations = async () => {
    const read = readOrder.commencer()
    try {
      setLoading(true)
      const list = await readDeclarations()
      const links = await readPhotoLinks(list.map(d => d.image_url))
      if (!readOrder.accepter(read)) return
      if (!links) showToast('Les photos n\'ont pas pu être chargées', 'error')
      setLiensPhotos(links ?? {})
      showList(list)
    } catch (error) {
      console.error('Erreur de chargement:', error.message)
      if (readOrder.estDepassee(read)) return
      setListError(true)
      showToast('Erreur de chargement des données', 'error')
    } finally {
      setLoading(false)
    }
  }

  // Background refresh: no loading screen, and photos already shown keep their link
  const refreshDeclarations = useEffectEvent(async () => {
    if (loading || document.hidden) return // Coming back to the tab already refreshes the list
    const read = readOrder.commencer()
    try {
      const list = await readDeclarations()
      const paths = photosADemander(list, liensPhotos)
      const links = await readPhotoLinks(paths)
      if (!readOrder.accepter(read)) return
      // Without a new link the old one is dropped: the next refresh asks for it again
      setLiensPhotos(previous => ({ ...previous, ...Object.fromEntries(paths.map(p => [p, links?.[p]])) }))
      showList(list)
    } catch (error) {
      console.error('Erreur d\'actualisation:', error.message)
      if (readOrder.estDepassee(read)) return
      // Once per outage, not every minute
      if (!refreshFailed.current) showToast('La liste n\'a pas pu être actualisée. Nouvel essai dans une minute.', 'error')
      refreshFailed.current = true
    }
  })

  useEffect(() => {
    if (!session || !isAdmin) return
    // The session also changes when it is renewed or when the admin comes back to the tab
    if (listShown.current) refreshDeclarations()
    else fetchDeclarations()
  }, [session, isAdmin])

  useEffect(() => {
    if (!isAdmin) return
    const timer = setInterval(() => refreshDeclarations(), PERIODE_RELECTURE_MS)
    return () => clearInterval(timer)
  }, [isAdmin])

  // Helper function for document names
  const getDocName = (id) => {
    const types = {
      1: "CNI",
      2: "Passeport",
      3: "Permis",
      4: "Extrait",
      5: "Autre"
    }
    return types[id] || "Inconnu"
  }

  // Calculate statistics
  const stats = useMemo(() => ({
    total: declarations.length,
    found: declarations.filter(d => d.status === 'RETROUVE').length,
    pending: declarations.filter(d => d.status === 'EN_ATTENTE').length,
    lost: declarations.filter(d => d.status !== 'RETROUVE').length
  }), [declarations])

  // Recent pending declarations for notifications
  const recentPendingDeclarations = useMemo(() => {
    return declarations
      .filter(d => d.status === 'EN_ATTENTE')
      .slice(0, 3)
  }, [declarations])

  // Users data - group by user_id
  const usersData = useMemo(() => {
    const userMap = new Map()
    declarations.forEach(d => {
      const userId = d.user_id || 'unknown'
      const userName = d.profiles?.full_name || 'Utilisateur inconnu'
      
      if (!userMap.has(userId)) {
        userMap.set(userId, { userId, userName, count: 0, lastActivity: null })
      }
      const user = userMap.get(userId)
      user.count++
      const incidentDate = new Date(d.incident_date)
      if (!user.lastActivity || incidentDate > user.lastActivity) {
        user.lastActivity = incidentDate
      }
    })
    return Array.from(userMap.values()).sort((a, b) => b.count - a.count)
  }, [declarations])

  // Top locations
  const topLocations = useMemo(() => {
    const locationMap = new Map()
    declarations.forEach(d => {
      const location = d.incident_location || 'Non spécifié'
      locationMap.set(location, (locationMap.get(location) || 0) + 1)
    })
    return Array.from(locationMap.entries())
      .sort((a, b) => b[1] - a[1])
      .slice(0, 3)
      .map(([name, count]) => ({ name, count, percentage: Math.round((count / declarations.length) * 100) }))
  }, [declarations])

  // An empty list after a failed load does not mean that there is no declaration
  const listUnavailable = listError && declarations.length === 0

  // Filter declarations
  const filteredDeclarations = declarations.filter(item => {
    const query = searchQuery.toLowerCase()
    const userName = item.profiles?.full_name?.toLowerCase() || ''
    return (
      getDocName(item.document_type_id).toLowerCase().includes(query) ||
      (item.incident_location && item.incident_location.toLowerCase().includes(query)) ||
      (item.description && item.description.toLowerCase().includes(query)) ||
      userName.includes(query)
    )
  })

  // ACTIONS

  const handleDelete = async (id) => {
    if (!window.confirm('Êtes-vous sûr de vouloir supprimer cette déclaration ? Cette action est irréversible.')) return
    try {
      await supprimerDeclaration(supabase, id)
      readOrder.perimer()
      setDeclarations(previous => previous.filter(d => d.id !== id))
      showToast('Déclaration supprimée avec succès', 'success')
    } catch (error) {
      showToast('Erreur lors de la suppression: ' + error.message, 'error')
    }
  }

  // Returns an error message, or null once the change is saved
  const saveStatus = async (item, status, reason) => {
    setChangingStatusId(item.id)
    try {
      const { ligne, liens, photoIllisible } = await changerStatutEtPhoto(supabase, item, status, reason)
      readOrder.perimer()
      setLiensPhotos(previous => ({ ...previous, ...liens }))
      setDeclarations(previous => previous.map(d => d.id === item.id ? { ...d, ...ligne } : d))
      const message = `Nouveau statut : ${statutDe(ligne.status).libelle}`
      if (photoIllisible) showToast(`${message}. La photo n'a pas pu être chargée, actualisez la liste.`, 'error')
      else showToast(message, 'success')
      return null
    } catch (error) {
      console.error('Erreur de changement de statut:', error.message)
      return 'Erreur de mise à jour: ' + error.message
    } finally {
      setChangingStatusId(null)
    }
  }

  const handleChangeStatus = async (item, status) => {
    if (status === 'REJETEE') {
      setDeclarationToReject(item) // The dialog asks for the reason first
      return
    }
    if (status === 'RETROUVE' &&
      !window.confirm('Marquer cette déclaration comme retrouvée ? C\'est définitif : elle sera close et son statut ne pourra plus changer.')) return
    const message = await saveStatus(item, status)
    if (message) showToast(message, 'error')
  }

  const handleReject = async (reason) => {
    const message = await saveStatus(declarationToReject, 'REJETEE', reason)
    if (!message) setDeclarationToReject(null)
    return message
  }

  const handleDeleteUser = async (userId) => {
    if (userId === session?.user?.id) {
      alert("Vous ne pouvez pas supprimer votre propre compte admin ici !")
      return
    }
    if (!window.confirm('⚠️ ATTENTION : Voulez-vous supprimer DÉFINITIVEMENT cet utilisateur ?')) return
    try {
      await supprimerCompte(supabase, userId)
      readOrder.perimer()
      setDeclarations(previous => previous.filter(d => d.user_id !== userId))
      showToast('Utilisateur et toutes ses données supprimés avec succès', 'success')
    } catch (error) {
      showToast('Erreur lors de la suppression: ' + error.message, 'error')
    }
  }

  // --- EXPORT PDF CORRIGÉ AVEC AUTOTABLE ---
  const handleExportPDF = () => {
    try {
      const doc = new jsPDF()
      const pageWidth = doc.internal.pageSize.getWidth()
      
      const now = new Date()
      const formattedDate = now.toLocaleDateString('fr-FR', {
        day: '2-digit', month: '2-digit', year: 'numeric'
      })
      const formattedTime = now.toLocaleTimeString('fr-FR', {
        hour: '2-digit', minute: '2-digit'
      })

      // Header Vert
      doc.setFillColor(15, 76, 58) 
      doc.rect(0, 0, pageWidth, 25, 'F')
      doc.setFontSize(20)
      doc.setTextColor(255, 255, 255)
      doc.text('Rapport PertePiece', 14, 16)
      
      doc.setFontSize(12)
      doc.text(`${formattedDate} - ${formattedTime}`, pageWidth - 14, 16, { align: 'right' })
      
      doc.setTextColor(100)
      doc.setFontSize(10)
      doc.text(`Généré par : ${adminName}`, 14, 35)
      
      // Stats Summary Box
      doc.setDrawColor(200)
      doc.setFillColor(245, 247, 250)
      doc.roundedRect(14, 40, pageWidth - 28, 30, 3, 3, 'FD')
      
      doc.setFontSize(14)
      doc.setTextColor(0)
      doc.text('Statistiques Globales', 20, 50)
      
      doc.setFontSize(12)
      doc.setTextColor(80)
      doc.text(`Total: ${stats.total || 0}`, 20, 62)
      doc.setTextColor(0, 150, 0)
      doc.text(`Retrouvés: ${stats.found || 0}`, 70, 62)
      doc.setTextColor(200, 100, 0)
      doc.text(`En attente: ${stats.pending || 0}`, 120, 62)
      
      // Table
      const foundItems = declarations.filter(d => d.status === 'RETROUVE')
      
      if (foundItems.length > 0) {
        doc.setFontSize(14)
        doc.setTextColor(0)
        doc.text('Détail des Objets Retrouvés', 14, 85)
        
        const tableData = foundItems.map(item => [
          getDocName(item.document_type_id),
          formatDateFR(item.incident_date),
          item.incident_location || '-',
          (item.description || '').substring(0, 40) + (item.description?.length > 40 ? '...' : '')
        ])
        
        // --- UTILISATION CORRECTE DE AUTOTABLE ---
        autoTable(doc, {
          startY: 90,
          head: [['Type', 'Date', 'Lieu', 'Description']],
          body: tableData,
          theme: 'grid',
          headStyles: { fillColor: [15, 76, 58] },
          styles: { fontSize: 10 }
        })
      } else {
        doc.text('Aucun objet retrouvé pour le moment.', 14, 90)
      }
      
      const pageHeight = doc.internal.pageSize.getHeight()
      doc.setFontSize(8)
      doc.setTextColor(150)
      doc.text('PertePiece Administration System', pageWidth / 2, pageHeight - 10, { align: 'center' })
      ajouterMention(doc)
      
      doc.save(`rapport-pertepiece-${formattedDate.replace(/\//g, '-')}.pdf`)
      showToast('Rapport PDF téléchargé', 'success')
    } catch (error) {
      console.error("Erreur PDF:", error)
      alert("Erreur technique lors de la création du PDF. Vérifiez la console.")
    }
  }

  // Save settings - Update profile in database
  const handleSaveSettings = async () => {
    if (!session?.user?.id) {
      showToast('Erreur: Session non valide', 'error')
      return
    }

    if (!adminName.trim()) {
      showToast('Le nom ne peut pas être vide', 'error')
      return
    }

    try {
      const { error } = await supabase
        .from('profiles')
        .update({ full_name: adminName.trim() })
        .eq('id', session.user.id)

      if (error) throw error

      showToast('Profil mis à jour avec succès', 'success')
    } catch (error) {
      console.error('Erreur mise à jour profil:', error)
      showToast('Erreur lors de la mise à jour: ' + error.message, 'error')
    }
  }

  const menuItems = [
    { id: 'dashboard', icon: LayoutDashboard, label: 'Tableau de bord' },
    { id: 'users', icon: Users, label: 'Utilisateurs' },
    { id: 'reports', icon: FileText, label: 'Rapports' },
    { id: 'audit', icon: ShieldAlert, label: 'Audit' },
    { id: 'settings', icon: Settings, label: 'Paramètres' },
  ]

  const getHeaderInfo = () => {
    switch (activeTab) {
      case 'dashboard':
        return { title: 'Tableau de bord', subtitle: 'Gérez les déclarations de perte' }
      case 'users':
        return { title: 'Utilisateurs', subtitle: 'Activité des utilisateurs' }
      case 'reports':
        return { title: 'Rapports', subtitle: 'Statistiques et analyses' }
      case 'audit':
        return { title: 'Historique d\'Audit', subtitle: 'Journal des suppressions' }
      case 'settings':
        return { title: 'Paramètres', subtitle: 'Configuration de l\'application' }
      default:
        return { title: 'Tableau de bord', subtitle: '' }
    }
  }

  const headerInfo = getHeaderInfo()

  if ((authLoading && !session) || (session && !currentAccess)) {
    return (
      <div className="min-h-screen bg-linear-to-br from-primary-500 via-primary-600 to-primary-700 flex items-center justify-center">
        <div className="text-center">
          <RefreshCw className="w-10 h-10 text-white animate-spin mx-auto mb-4" />
          <p className="text-white/80">Chargement...</p>
        </div>
      </div>
    )
  }

  const toastMessage = toast.show && (
    <Toast 
      key={toast.id}
      message={toast.message} 
      type={toast.type} 
      onClose={closeToast} 
    />
  )

  if (!session) {
    return (
      <>
        {toastMessage}
        <LoginPage onLogin={handleLogin} isLoading={authLoading} />
      </>
    )
  }

  if (!isAdmin) {
    return (
      <>
        {toast.type === 'error' && toastMessage /* No « Connexion réussie » next to a refusal */}
        <AccessDenied
          email={session.user.email}
          unreadable={currentAccess === 'erreur'}
          onRetry={() => {
            setAccess(null) // Shows the loading screen, even if the answer is the same
            setAccessAttempt(n => n + 1)
          }}
          onLogout={handleLogout}
        />
      </>
    )
  }

  const renderDashboard = () => (
    <div className="animate-fade-in">
      <div className="grid grid-cols-1 md:grid-cols-3 gap-6 mb-8">
        <div className="stat-card">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-medium text-gray-500 dark:text-gray-400">Total Déclarations</p>
              <p className="text-3xl font-bold text-gray-900 dark:text-white mt-1">{stats.total}</p>
            </div>
            <div className="w-14 h-14 bg-linear-to-br from-primary-100 to-primary-200 rounded-2xl flex items-center justify-center">
              <FileText className="w-7 h-7 text-primary-600" />
            </div>
          </div>
          <div className="mt-4 pt-4 border-t border-gray-100 dark:border-gray-700">
            <span className="text-xs text-gray-500 dark:text-gray-400">Toutes les déclarations enregistrées</span>
          </div>
        </div>

        <div className="stat-card">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-medium text-gray-500 dark:text-gray-400">Objets Retrouvés</p>
              <p className="text-3xl font-bold text-emerald-600 mt-1">{stats.found}</p>
            </div>
            <div className="w-14 h-14 bg-linear-to-br from-emerald-100 to-emerald-200 rounded-2xl flex items-center justify-center">
              <CheckCircle2 className="w-7 h-7 text-emerald-600" />
            </div>
          </div>
          <div className="mt-4 pt-4 border-t border-gray-100 dark:border-gray-700">
            <div className="flex items-center gap-2">
              <span className="badge badge-success">RETROUVÉ</span>
              <span className="text-xs text-gray-500 dark:text-gray-400">Documents récupérés</span>
            </div>
          </div>
        </div>

        <div className="stat-card">
          <div className="flex items-center justify-between">
            <div>
              <p className="text-sm font-medium text-gray-500 dark:text-gray-400">En Attente</p>
              <p className="text-3xl font-bold text-amber-600 mt-1">{stats.pending}</p>
            </div>
            <div className="w-14 h-14 bg-linear-to-br from-amber-100 to-amber-200 rounded-2xl flex items-center justify-center">
              <Clock className="w-7 h-7 text-amber-600" />
            </div>
          </div>
          <div className="mt-4 pt-4 border-t border-gray-100 dark:border-gray-700">
            <div className="flex items-center gap-2">
              <span className="badge badge-warning">EN ATTENTE</span>
              <span className="text-xs text-gray-500 dark:text-gray-400">À traiter</span>
            </div>
          </div>
        </div>
      </div>

      <div className="bg-white dark:bg-gray-800 rounded-2xl shadow-sm border border-gray-100 dark:border-gray-700 overflow-hidden">
        <div className="px-6 py-4 border-b border-gray-100 dark:border-gray-700 flex items-center justify-between">
          <div>
            <h3 className="text-lg font-semibold text-gray-900 dark:text-white">Déclarations récentes</h3>
            <p className="text-sm text-gray-500 dark:text-gray-400">{filteredDeclarations.length} résultat(s)</p>
          </div>
          
          <div className="flex items-center gap-3">
            <div className="relative">
              <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400 dark:text-gray-500" />
              <input
                type="text"
                placeholder="Filtrer par nom, lieu..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                className="pl-10 pr-4 py-2 w-64 bg-gray-50 dark:bg-gray-700 border border-gray-200 dark:border-gray-600 rounded-xl text-sm text-gray-900 dark:text-gray-100 placeholder-gray-400 dark:placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:border-primary-300 dark:focus:border-primary-500 transition-all"
              />
            </div>
            
            <button
              onClick={fetchDeclarations}
              disabled={loading}
              className="flex items-center gap-2 px-4 py-2 bg-primary-500 hover:bg-primary-600 text-white rounded-xl font-medium text-sm transition-colors disabled:opacity-50"
            >
              <RefreshCw className={`w-4 h-4 ${loading ? 'animate-spin' : ''}`} />
              Actualiser
            </button>
          </div>
        </div>

        {loading ? (
          <div className="flex items-center justify-center py-20">
            <div className="flex flex-col items-center gap-4">
              <RefreshCw className="w-8 h-8 text-primary-500 animate-spin" />
              <p className="text-gray-500 dark:text-gray-400">Chargement des données...</p>
            </div>
          </div>
        ) : filteredDeclarations.length === 0 ? (
          <div className="flex items-center justify-center py-20">
            <div className="text-center">
              <div className="w-20 h-20 bg-gray-100 rounded-full flex items-center justify-center mx-auto mb-4">
                <FileSearch className="w-10 h-10 text-gray-400" />
              </div>
              <h4 className="text-lg font-semibold text-gray-900 dark:text-white mb-2">
                {listUnavailable ? 'Liste indisponible' : 'Aucune déclaration'}
              </h4>
              <p className="text-gray-500 dark:text-gray-400 max-w-sm">
                {listUnavailable
                  ? "Les déclarations n'ont pas pu être chargées. Vérifiez votre connexion puis actualisez."
                  : searchQuery
                    ? "Aucun résultat ne correspond à votre recherche."
                    : "Il n'y a pas encore de déclarations enregistrées."}
              </p>
            </div>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Déclarant</th>
                  <th>Type</th>
                  <th>Date</th>
                  <th>Lieu</th>
                  <th>Statut</th>
                  <th>Description</th>
                  <th className="text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {filteredDeclarations.map((item) => (
                  <tr key={item.id}>
                    <td>
                      <button
                        type="button"
                        id={`ouvrir-${item.id}`}
                        onClick={() => setOpenDeclarationId(item.id)}
                        className="flex items-center gap-3 text-left cursor-pointer hover:underline"
                        aria-haspopup="dialog"
                        title="Voir la déclaration"
                      >
                        <PhotoPreuve
                          key={liensPhotos[item.image_url]}
                          lien={liensPhotos[item.image_url]}
                          demanderLien={() => demanderLienPhoto(item.image_url)}
                        />
                        <span className="text-sm font-medium text-gray-900 dark:text-white">
                          {item.profiles?.full_name || 'Utilisateur inconnu'}
                        </span>
                      </button>
                    </td>
                    <td>
                      <span className="font-semibold text-gray-900 dark:text-white">
                        {getDocName(item.document_type_id)}
                      </span>
                    </td>
                    <td>
                      <span className="text-gray-600 dark:text-gray-300">
                        {formatDateFR(item.incident_date)}
                      </span>
                    </td>
                    <td className="text-gray-600 dark:text-gray-300">{item.incident_location}</td>
                    <td>
                      <span className={`badge whitespace-nowrap ${statutDe(item.status).badge}`}>
                        {statutDe(item.status).libelle}
                      </span>
                      {item.status === 'REJETEE' && (
                        <p
                          className="mt-1 max-w-32 truncate text-xs text-gray-500 dark:text-gray-400"
                          title={item.admin_comment}
                        >
                          {item.admin_comment}
                        </p>
                      )}
                    </td>
                    <td className="max-w-44 truncate text-gray-600 dark:text-gray-300" title={item.description}>{item.description}</td>
                    <td className="text-right">
                      <div className="flex items-center justify-end gap-1">
                        <ActionsStatut
                          statut={item.status}
                          desactive={changingStatusId === item.id}
                          onChoisir={(status) => handleChangeStatus(item, status)}
                        />
                        <button
                          onClick={() => handleDelete(item.id)}
                          className="p-2 rounded-lg hover:bg-red-50 text-gray-400 hover:text-red-500 transition-colors"
                          title="Supprimer"
                        >
                          <Trash2 className="w-5 h-5" />
                        </button>
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Incident Map Section */}
      <div className="mt-8 bg-white dark:bg-gray-800 rounded-2xl shadow-sm border border-gray-100 dark:border-gray-700 overflow-hidden">
        <div className="px-6 py-4 border-b border-gray-100 dark:border-gray-700">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 bg-linear-to-br from-blue-100 to-blue-200 dark:from-blue-900/50 dark:to-blue-800/50 rounded-xl flex items-center justify-center">
              <MapPin className="w-5 h-5 text-blue-600 dark:text-blue-400" />
            </div>
            <div>
              <h3 className="text-lg font-semibold text-gray-900 dark:text-white">Carte des Incidents</h3>
              <p className="text-sm text-gray-500 dark:text-gray-400">Visualisation géographique des déclarations</p>
            </div>
          </div>
        </div>
        
        <div className="p-4">
          <div className="rounded-xl overflow-hidden border border-gray-200 dark:border-gray-600" style={{ height: '400px' }}>
            <MapContainer 
              center={ABIDJAN_CENTER} 
              zoom={12} 
              style={{ height: '100%', width: '100%' }}
              scrollWheelZoom={true}
            >
              <TileLayer
                attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
                url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
              />
              {declarations.map((item) => {
                const coords = getCoordinates(item.incident_location)
                if (!coords) return null
                return (
                  <Marker key={item.id} position={coords}>
                    <Popup>
                      <div className="text-sm">
                        <p className="font-semibold text-gray-900">{getDocName(item.document_type_id)}</p>
                        <p className="text-gray-600">📍 {item.incident_location}</p>
                        <p className="text-gray-500 text-xs mt-1">📅 {formatDateFR(item.incident_date)}</p>
                        <span className={`inline-block mt-2 px-2 py-0.5 rounded-full text-xs font-medium ${statutDe(item.status).couleurs}`}>
                          {statutDe(item.status).libelle}
                        </span>
                      </div>
                    </Popup>
                  </Marker>
                )
              })}
            </MapContainer>
          </div>
          
          {/* Map Legend */}
          <div className="mt-4 flex items-center justify-between text-sm">
            <p className="text-gray-500 dark:text-gray-400">
              {declarations.filter(d => getCoordinates(d.incident_location)).length} incident(s) localisé(s) sur la carte
            </p>
            <div className="flex items-center gap-4">
              <span className="flex items-center gap-1.5">
                <span className="w-3 h-3 bg-blue-500 rounded-full"></span>
                <span className="text-gray-600 dark:text-gray-300">Marqueur d'incident</span>
              </span>
            </div>
          </div>
        </div>
      </div>
    </div>
  )

  const renderUsers = () => (
    <div className="animate-fade-in">
      <div className="bg-white dark:bg-gray-800 rounded-2xl shadow-sm border border-gray-100 dark:border-gray-700 overflow-hidden">
        <div className="px-6 py-4 border-b border-gray-100 dark:border-gray-700">
          <h3 className="text-lg font-semibold text-gray-900 dark:text-white">Liste des utilisateurs</h3>
          <p className="text-sm text-gray-500 dark:text-gray-400">{usersData.length} utilisateur(s) actif(s)</p>
        </div>

        {usersData.length === 0 ? (
          <div className="flex items-center justify-center py-20">
            <div className="text-center">
              <div className="w-20 h-20 bg-gray-100 rounded-full flex items-center justify-center mx-auto mb-4">
                <Users className="w-10 h-10 text-gray-400" />
              </div>
              <h4 className="text-lg font-semibold text-gray-900 dark:text-white mb-2">
                {listUnavailable ? 'Liste indisponible' : 'Aucun utilisateur'}
              </h4>
              <p className="text-gray-500 dark:text-gray-400 max-w-sm">
                {listUnavailable
                  ? "Les utilisateurs n'ont pas pu être chargés. Vérifiez votre connexion puis actualisez le tableau de bord."
                  : "Aucune déclaration n'a été enregistrée."}
              </p>
            </div>
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="data-table">
              <thead>
                <tr>
                  <th>Utilisateur</th>
                  <th>ID Utilisateur</th>
                  <th>Nombre de déclarations</th>
                  <th>Dernière activité</th>
                  <th className="text-right">Actions</th>
                </tr>
              </thead>
              <tbody>
                {usersData.map((user, index) => (
                  <tr key={user.userId}>
                    <td>
                      <div className="flex items-center gap-3">
                        <div className="w-10 h-10 bg-linear-to-br from-primary-400 to-primary-600 rounded-full flex items-center justify-center text-white font-semibold">
                          <User className="w-5 h-5" />
                        </div>
                        <div className="flex flex-col">
                            <span className="font-medium text-gray-900 dark:text-white">{user.userName}</span>
                            <span className="text-xs text-gray-500">Utilisateur {index + 1}</span>
                        </div>
                      </div>
                    </td>
                    <td>
                      <code className="text-xs bg-gray-100 px-2 py-1 rounded-lg text-gray-600">
                        {user.userId.length > 12 ? `${user.userId.substring(0, 12)}...` : user.userId}
                      </code>
                    </td>
                    <td>
                      <div className="flex items-center gap-2">
                        <span className="text-lg font-bold text-primary-600">{user.count}</span>
                        <span className="text-sm text-gray-500">déclaration(s)</span>
                      </div>
                    </td>
                    <td className="text-gray-600">
                      {user.lastActivity ? formatDateFR(user.lastActivity) : '-'}
                    </td>
                    <td className="text-right">
                      <button
                        onClick={() => handleDeleteUser(user.userId)}
                        className="p-2 rounded-lg hover:bg-red-50 text-gray-400 hover:text-red-500 transition-colors"
                        title="Supprimer l'utilisateur"
                      >
                        <Trash2 className="w-5 h-5" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  )

  const renderReports = () => {
    const foundPercentage = stats.total > 0 ? Math.round((stats.found / stats.total) * 100) : 0
    const lostPercentage = 100 - foundPercentage

    return (
      <div className="animate-fade-in space-y-6">
        <div className="flex items-center justify-between">
          <div>
            <h3 className="text-lg font-semibold text-gray-900 dark:text-white">Statistiques et Analyses</h3>
            <p className="text-sm text-gray-500 dark:text-gray-400">Visualisez les données de vos déclarations</p>
          </div>
          <button
            onClick={handleExportPDF}
            className="flex items-center gap-2 px-4 py-2.5 bg-primary-500 hover:bg-primary-600 text-white rounded-xl font-medium text-sm transition-colors shadow-lg shadow-primary-500/30"
          >
            <Download className="w-4 h-4" />
            📄 Télécharger le rapport
          </button>
        </div>

        <div className="bg-white dark:bg-gray-800 rounded-2xl shadow-sm border border-gray-100 dark:border-gray-700 p-6">
          <div className="flex items-center gap-3 mb-6">
            <div className="w-10 h-10 bg-linear-to-br from-primary-100 to-primary-200 dark:from-primary-900/50 dark:to-primary-800/50 rounded-xl flex items-center justify-center">
              <TrendingUp className="w-5 h-5 text-primary-600 dark:text-primary-400" />
            </div>
            <div>
              <h3 className="text-lg font-semibold text-gray-900 dark:text-white">Répartition Perdus vs Retrouvés</h3>
              <p className="text-sm text-gray-500 dark:text-gray-400">Sur un total de {stats.total} déclaration(s)</p>
            </div>
          </div>

          <div className="space-y-4">
            <div>
              <div className="flex items-center justify-between mb-2">
                <span className="text-sm font-medium text-gray-700 dark:text-gray-300">Non retrouvés</span>
                <span className="text-sm font-bold text-amber-600">{lostPercentage}%</span>
              </div>
              <div className="progress-bar">
                <div 
                  className="progress-fill bg-linear-to-r from-amber-400 to-amber-500"
                  style={{ width: `${lostPercentage}%` }}
                />
              </div>
              <p className="text-xs text-gray-500 dark:text-gray-400 mt-1">{stats.lost} déclaration(s)</p>
            </div>

            <div>
              <div className="flex items-center justify-between mb-2">
                <span className="text-sm font-medium text-gray-700 dark:text-gray-300">Retrouvés</span>
                <span className="text-sm font-bold text-emerald-600">{foundPercentage}%</span>
              </div>
              <div className="progress-bar">
                <div 
                  className="progress-fill bg-linear-to-r from-emerald-400 to-emerald-500"
                  style={{ width: `${foundPercentage}%` }}
                />
              </div>
              <p className="text-xs text-gray-500 dark:text-gray-400 mt-1">{stats.found} déclaration(s)</p>
            </div>
          </div>
        </div>

        <div className="bg-white dark:bg-gray-800 rounded-2xl shadow-sm border border-gray-100 dark:border-gray-700 p-6">
          <div className="flex items-center gap-3 mb-6">
            <div className="w-10 h-10 bg-linear-to-br from-accent-100 to-accent-200 dark:from-accent-900/50 dark:to-accent-800/50 rounded-xl flex items-center justify-center">
              <MapPin className="w-5 h-5 text-accent-600 dark:text-accent-400" />
            </div>
            <div>
              <h3 className="text-lg font-semibold text-gray-900 dark:text-white">Top 3 des lieux les plus fréquents</h3>
              <p className="text-sm text-gray-500 dark:text-gray-400">Zones avec le plus de pertes signalées</p>
            </div>
          </div>

          {topLocations.length === 0 ? (
            <div className="text-center py-8">
              <p className="text-gray-500 dark:text-gray-400">Aucune donnée de localisation disponible</p>
            </div>
          ) : (
            <div className="space-y-4">
              {topLocations.map((location, index) => (
                <div key={location.name} className="flex items-center gap-4">
                  <div className={`w-8 h-8 rounded-lg flex items-center justify-center font-bold text-white ${
                    index === 0 ? 'bg-linear-to-br from-amber-400 to-amber-500' :
                    index === 1 ? 'bg-linear-to-br from-gray-400 to-gray-500' :
                    'bg-linear-to-br from-orange-300 to-orange-400'
                  }`}>
                    {index + 1}
                  </div>
                  <div className="flex-1">
                    <div className="flex items-center justify-between mb-1">
                      <span className="font-medium text-gray-900 dark:text-white">{location.name}</span>
                      <span className="text-sm text-gray-500 dark:text-gray-400">{location.count} déclaration(s)</span>
                    </div>
                    <div className="progress-bar h-2">
                      <div 
                        className="progress-fill bg-linear-to-r from-primary-400 to-primary-500"
                        style={{ width: `${location.percentage}%` }}
                      />
                    </div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    )
  }

  const renderSettings = () => (
    <div className="animate-fade-in">
      <div className="max-w-2xl">
        <div className="bg-white dark:bg-gray-800 rounded-2xl shadow-sm border border-gray-100 dark:border-gray-700 p-6">
          <h3 className="text-lg font-semibold text-gray-900 dark:text-white mb-6">Paramètres du compte</h3>
          
          <div className="space-y-6">
            <div>
              <label className="form-label">Nom de l'administrateur</label>
              <input
                type="text"
                value={adminName}
                onChange={(e) => setAdminName(e.target.value)}
                className="form-input"
                placeholder="Votre nom"
              />
            </div>

            <div>
              <label className="form-label">Email de notification</label>
              <input
                type="email"
                value={notificationEmail}
                onChange={(e) => setNotificationEmail(e.target.value)}
                className="form-input"
                placeholder="email@exemple.com"
              />
              <p className="text-xs text-gray-500 dark:text-gray-400 mt-2">Les alertes seront envoyées à cette adresse</p>
            </div>

            <button
              onClick={handleSaveSettings}
              className="flex items-center gap-2 px-6 py-3 bg-primary-500 hover:bg-primary-600 text-white rounded-xl font-medium transition-colors"
            >
              <Save className="w-5 h-5" />
              Enregistrer les modifications
            </button>
          </div>
        </div>

        <div className="bg-white dark:bg-gray-800 rounded-2xl shadow-sm border border-gray-100 dark:border-gray-700 p-6 mt-6">
          <h3 className="text-lg font-semibold text-gray-900 dark:text-white mb-4">Session</h3>
          <p className="text-sm text-gray-500 dark:text-gray-400 mb-4">
            Connecté en tant que: <span className="font-medium text-gray-700 dark:text-gray-300">{session?.user?.email}</span>
          </p>
          <button
            onClick={handleLogout}
            className="flex items-center gap-2 px-6 py-3 bg-red-50 hover:bg-red-100 text-red-600 rounded-xl font-medium transition-colors"
          >
            <LogOut className="w-5 h-5" />
            Se déconnecter
          </button>
        </div>
      </div>
    </div>
  )

  // Render Audit History
  const renderAudit = () => (
    <div className="animate-fade-in">
        <div className="bg-white dark:bg-gray-800 rounded-2xl shadow-sm border border-gray-100 dark:border-gray-700 overflow-hidden">
          <div className="px-6 py-4 border-b border-gray-100 dark:border-gray-700">
            <div className="flex items-center gap-3">
              <div className="w-10 h-10 bg-linear-to-br from-red-100 to-red-200 dark:from-red-900/50 dark:to-red-800/50 rounded-xl flex items-center justify-center">
                <ShieldAlert className="w-5 h-5 text-red-600 dark:text-red-400" />
              </div>
              <div>
                <h3 className="text-lg font-semibold text-gray-900 dark:text-white">Journal des Suppressions</h3>
                <p className="text-sm text-gray-500 dark:text-gray-400">{archivedDeclarations.length} enregistrement(s) archivé(s)</p>
              </div>
            </div>
          </div>

          {auditLoading ? (
            <div className="flex items-center justify-center py-20">
              <div className="flex flex-col items-center gap-4">
                <RefreshCw className="w-8 h-8 text-primary-500 animate-spin" />
                <p className="text-gray-500 dark:text-gray-400">Chargement des archives...</p>
              </div>
            </div>
          ) : archivedDeclarations.length === 0 ? (
            <div className="flex items-center justify-center py-20">
              <div className="text-center">
                <div className="w-20 h-20 bg-gray-100 dark:bg-gray-700 rounded-full flex items-center justify-center mx-auto mb-4">
                  <ShieldAlert className="w-10 h-10 text-gray-400" />
                </div>
                <h4 className="text-lg font-semibold text-gray-900 dark:text-white mb-2">Aucune suppression</h4>
                <p className="text-gray-500 dark:text-gray-400">L'historique d'audit est vide.</p>
              </div>
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="data-table">
                <thead>
                  <tr>
                    <th>Type Document</th>
                    <th>Lieu de l'incident</th>
                    <th>Date Incident</th>
                    <th>Supprimé le</th>
                    <th>Supprimé par</th>
                    <th>ID Original</th>
                  </tr>
                </thead>
                <tbody>
                  {archivedDeclarations.map((item) => (
                    <tr key={item.id}>
                      <td>
                        <span className="font-semibold text-gray-900 dark:text-white">
                          {getDocName(item.document_type_id)}
                        </span>
                      </td>
                      <td className="text-gray-600 dark:text-gray-300">
                        {item.incident_location || '-'}
                      </td>
                      <td className="text-gray-600 dark:text-gray-300">
                        {formatDateFR(item.incident_date)}
                      </td>
                      <td>
                        <span className="text-red-600 dark:text-red-400 font-medium">
                          {item.deleted_at ? new Date(item.deleted_at).toLocaleString('fr-FR', {
                            day: '2-digit',
                            month: '2-digit',
                            year: 'numeric',
                            hour: '2-digit',
                            minute: '2-digit'
                          }) : '-'}
                        </span>
                      </td>
                      <td>
                        <code className="text-xs bg-gray-100 dark:bg-gray-700 px-2 py-1 rounded-lg text-gray-600 dark:text-gray-300">
                          {item.deleted_by ? `${item.deleted_by.substring(0, 8)}...` : 'Système'}
                        </code>
                      </td>
                      <td>
                        <code className="text-xs bg-amber-50 dark:bg-amber-900/30 px-2 py-1 rounded-lg text-amber-700 dark:text-amber-400">
                          {item.original_id || item.id}
                        </code>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>

        {/* Audit Info Card */}
        <div className="mt-6 bg-amber-50 dark:bg-amber-900/20 border border-amber-200 dark:border-amber-700 rounded-xl p-4">
          <div className="flex items-start gap-3">
            <AlertCircle className="w-5 h-5 text-amber-600 dark:text-amber-400 mt-0.5" />
            <div>
              <p className="text-sm font-medium text-amber-800 dark:text-amber-300">À propos de l'audit</p>
              <p className="text-sm text-amber-700 dark:text-amber-400 mt-1">
                Ce journal enregistre automatiquement toutes les suppressions de déclarations. 
                Les données sont préservées à des fins de sécurité et de traçabilité.
              </p>
            </div>
          </div>
      </div>
    </div>
  )

  const renderContent = () => {
    switch (activeTab) {
      case 'dashboard':
        return renderDashboard()
      case 'users':
        return renderUsers()
      case 'reports':
        return renderReports()
      case 'audit':
        return renderAudit()
      case 'settings':
        return renderSettings()
      default:
        return renderDashboard()
    }
  }

  return (
    <div className="flex min-h-screen bg-background">
      {!openDeclaration && toastMessage}
      {openDeclaration && (
        <DetailDeclaration
          declaration={openDeclaration}
          typeDocument={getDocName(openDeclaration.document_type_id)}
          declarant={openDeclaration.profiles?.full_name || 'Utilisateur inconnu'}
          formaterDate={formatDateFR}
          lien={liensPhotos[openDeclaration.image_url]}
          demanderLien={() => demanderLienPhoto(openDeclaration.image_url)}
          onNouveauLien={(lien) => setLiensPhotos(previous => ({ ...previous, [openDeclaration.image_url]: lien }))}
          enCours={changingStatusId === openDeclaration.id}
          rejetOuvert={declarationToReject !== null}
          onChoisirStatut={(status) => handleChangeStatus(openDeclaration, status)}
          onFermer={() => setOpenDeclarationId(null)}
          idOuverture={`ouvrir-${openDeclaration.id}`}
        >
          {toastMessage}
        </DetailDeclaration>
      )}
      {declarationToReject && (
        <RejetDialog
          description={`${getDocName(declarationToReject.document_type_id)} de ${declarationToReject.profiles?.full_name || 'Utilisateur inconnu'}, ${declarationToReject.incident_location}`}
          onRejeter={handleReject}
          onFermer={() => setDeclarationToReject(null)}
        />
      )}

      <aside className="fixed left-0 top-0 h-full w-72 bg-white dark:bg-gray-900 border-r border-gray-200 dark:border-gray-700 flex flex-col z-50">
        <div className="p-6 border-b border-gray-100 dark:border-gray-800">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 bg-linear-to-br from-primary-500 to-primary-600 rounded-xl flex items-center justify-center shadow-lg shadow-primary-500/30">
              <FileSearch className="w-5 h-5 text-white" />
            </div>
            <div>
              <h1 className="text-lg font-bold text-gray-900 dark:text-white">PertePiece</h1>
              <p className="text-xs text-gray-500 dark:text-gray-400">Administration</p>
            </div>
          </div>
        </div>

        <nav className="flex-1 p-4 space-y-1">
          {menuItems.map((item) => (
            <button
              key={item.id}
              onClick={() => setActiveTab(item.id)}
              className={`sidebar-link w-full ${activeTab === item.id ? 'active' : ''}`}
            >
              <item.icon className="w-5 h-5" />
              <span>{item.label}</span>
            </button>
          ))}
        </nav>

        <div className="p-4 border-t border-gray-100 dark:border-gray-800">
          <div className="flex items-center gap-3 p-3 rounded-xl bg-gray-50 dark:bg-gray-800">
            <div className="w-10 h-10 bg-linear-to-br from-accent-400 to-accent-500 rounded-full flex items-center justify-center text-white font-semibold">
              {adminName.charAt(0).toUpperCase()}
            </div>
            <div className="flex-1">
              <p className="text-sm font-medium text-gray-900 dark:text-white">{adminName}</p>
              <p className="text-xs text-gray-500 dark:text-gray-400">Administrateur</p>
            </div>
            <ChevronDown className="w-4 h-4 text-gray-400" />
          </div>
        </div>
      </aside>

      <main className="flex-1 min-w-0 ml-72">
        <header className="sticky top-0 bg-white/80 dark:bg-gray-900/80 backdrop-blur-md border-b border-gray-200 dark:border-gray-700 z-40">
          <div className="flex items-center justify-between px-8 py-4">
            <div>
              <h2 className="text-2xl font-bold text-gray-900 dark:text-white">{headerInfo.title}</h2>
              <p className="text-sm text-gray-500 dark:text-gray-400">{headerInfo.subtitle}</p>
            </div>
            
            <div className="flex items-center gap-4">
              {/* Live Clock Badge */}
              <div 
                className="px-3 py-1.5 rounded-xl font-mono text-sm font-medium
                           bg-gray-900/10 dark:bg-white/10 backdrop-blur-sm
                           border border-gray-300/50 dark:border-white/20
                           text-gray-700 dark:text-gray-200
                           shadow-sm"
                title="Heure actuelle"
              >
                {currentTime.toLocaleTimeString('fr-FR', {
                  hour: '2-digit',
                  minute: '2-digit',
                  second: '2-digit',
                  hour12: false
                })}
              </div>
              
              <div className="relative">
                <Search className="absolute left-3 top-1/2 -translate-y-1/2 w-4 h-4 text-gray-400 dark:text-gray-500" />
                <input
                  type="text"
                  placeholder="Rechercher..."
                  className="pl-10 pr-4 py-2 w-64 bg-gray-100 dark:bg-gray-800 border-0 rounded-xl text-sm text-gray-900 dark:text-gray-100 placeholder-gray-400 dark:placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-primary-500/20 focus:bg-white dark:focus:bg-gray-700 transition-all"
                />
              </div>
              
              <button
                onClick={toggleDarkMode}
                className="p-2 rounded-xl hover:bg-gray-100 dark:hover:bg-gray-700 transition-colors"
                title={darkMode ? 'Mode clair' : 'Mode sombre'}
              >
                {darkMode ? (
                  <Sun className="w-5 h-5 text-amber-500" />
                ) : (
                  <Moon className="w-5 h-5 text-gray-600" />
                )}
              </button>
              
              <div className="relative" ref={notificationRef}>
                <button 
                  onClick={() => setShowNotifications(!showNotifications)}
                  className="relative p-2 rounded-xl hover:bg-gray-100 transition-colors"
                >
                  <Bell className="w-5 h-5 text-gray-600" />
                  {stats.pending > 0 && (
                    <span className="absolute top-1 right-1 w-2 h-2 bg-accent-500 rounded-full"></span>
                  )}
                </button>

                {showNotifications && (
                  <div className="absolute right-0 top-full mt-2 w-80 bg-white dark:bg-gray-800 rounded-xl shadow-xl border border-gray-100 dark:border-gray-700 py-2 animate-fade-in">
                    <div className="px-4 py-2 border-b border-gray-100 dark:border-gray-700">
                      <h4 className="font-semibold text-gray-900 dark:text-white">Notifications récentes</h4>
                      <p className="text-xs text-gray-500 dark:text-gray-400">{stats.pending} déclaration(s) en attente</p>
                    </div>
                    
                    {recentPendingDeclarations.length === 0 ? (
                      <div className="px-4 py-6 text-center">
                        <Bell className="w-8 h-8 text-gray-300 mx-auto mb-2" />
                        <p className="text-sm text-gray-500 dark:text-gray-400">Aucune nouvelle déclaration</p>
                      </div>
                    ) : (
                      <div className="max-h-64 overflow-y-auto">
                        {recentPendingDeclarations.map((item) => (
                          <div 
                            key={item.id} 
                            className="px-4 py-3 hover:bg-gray-50 dark:hover:bg-gray-700 transition-colors cursor-pointer border-b border-gray-50 dark:border-gray-700 last:border-0"
                            onClick={() => {
                              setActiveTab('dashboard')
                              setShowNotifications(false)
                            }}
                          >
                            <div className="flex items-start gap-3">
                              <div className="w-8 h-8 bg-linear-to-br from-accent-100 to-accent-200 rounded-lg flex items-center justify-center shrink-0">
                                <FileText className="w-4 h-4 text-accent-600" />
                              </div>
                              <div className="flex-1 min-w-0">
                                <p className="text-sm font-medium text-gray-900 dark:text-white">
                                  Nouvelle {getDocName(item.document_type_id)} déclarée
                                </p>
                                <p className="text-xs text-gray-500 dark:text-gray-400 truncate">
                                  📍 {item.incident_location || 'Lieu non spécifié'}
                                </p>
                                <p className="text-xs text-gray-400 mt-1">
                                  {formatDateFR(item.incident_date)}
                                </p>
                              </div>
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                    
                    <div className="px-4 py-2 border-t border-gray-100">
                      <button 
                        onClick={() => {
                          setActiveTab('dashboard')
                          setShowNotifications(false)
                        }}
                        className="text-sm text-primary-600 hover:text-primary-700 font-medium"
                      >
                        Voir toutes les déclarations
                      </button>
                    </div>
                  </div>
                )}
              </div>
              
              <div className="relative" ref={avatarRef}>
                <div 
                  onClick={() => setShowAvatarMenu(!showAvatarMenu)}
                  className="w-10 h-10 bg-linear-to-br from-primary-500 to-primary-600 rounded-full flex items-center justify-center text-white font-semibold cursor-pointer hover:shadow-lg hover:shadow-primary-500/30 transition-all"
                >
                  {adminName.charAt(0).toUpperCase()}
                </div>

                {showAvatarMenu && (
                  <div className="absolute right-0 top-full mt-2 w-56 bg-white rounded-xl shadow-xl border border-gray-100 py-2 animate-fade-in">
                    <div className="px-4 py-3 border-b border-gray-100">
                      <p className="font-medium text-gray-900">{adminName}</p>
                      <p className="text-xs text-gray-500 truncate">{session?.user?.email}</p>
                    </div>
                    
                    <button
                      onClick={() => {
                        setActiveTab('settings')
                        setShowAvatarMenu(false)
                      }}
                      className="w-full px-4 py-2 text-left text-sm text-gray-700 hover:bg-gray-50 transition-colors flex items-center gap-2"
                    >
                      <Settings className="w-4 h-4" />
                      Paramètres
                    </button>
                    
                    <button
                      onClick={handleLogout}
                      className="w-full px-4 py-2 text-left text-sm text-red-600 hover:bg-red-50 transition-colors flex items-center gap-2"
                    >
                      <LogOut className="w-4 h-4" />
                      Se déconnecter
                    </button>
                  </div>
                )}
              </div>
            </div>
          </div>
        </header>

        <div className="p-8">
          {renderContent()}
        </div>
      </main>
    </div>
  )
}

export default App