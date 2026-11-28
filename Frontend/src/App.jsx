import { useState, useEffect, useRef, useCallback } from 'react'
import {
    Search,
    ShieldCheck,
    FileText,
    ArrowLeft,
    Users,
    ArrowRight,
    Menu,
    X,
    Clock,
    IndianRupee,
    Building2,
    ChevronRight,
    CheckCircle2,
    Gavel,
    RefreshCw,
    Bell,
    Check,
} from 'lucide-react'

import AuthForm from './AuthForm'
import { getOfficerDashboard } from './api/dashboard'
import { getTenders, getTenderById, createTender, updateTender, deleteTender, closeTender as closeTenderApi, awardTender } from './api/tenders'
import { submitBid, updateBid, withdrawBid, getMyBids, getBidsForTender, decideBid } from './api/bids'
import {
    getNotifications,
    getUnreadCount,
    markNotificationAsRead,
    markAllNotificationsAsRead,
} from './api/notifications'
import './App.css'

const demoTenders = [
    {
        id: 'PX-2026-001',
        title: 'Smart City Infrastructure Development',
        department: 'Urban Development Department',
        category: 'Infrastructure',
        budget: '₹25,00,000',
        deadline: '15 Nov 2026',
        status: 'Open',
        description: 'Smart city infrastructure development project.',
    },
    {
        id: 'PX-2026-002',
        title: 'IT Equipment and Computer Systems',
        department: 'Department of Information Technology',
        category: 'Technology',
        budget: '₹8,50,000',
        deadline: '20 Nov 2026',
        status: 'Open',
        description: 'Supply of IT equipment and computer systems.',
    },
    {
        id: 'PX-2026-003',
        title: 'Road Maintenance and Repair Works',
        department: 'Public Works Department',
        category: 'Construction',
        budget: '₹42,00,000',
        deadline: '28 Nov 2026',
        status: 'Open',
        description: 'Road maintenance and repair works.',
    },
]

function formatDeadline(value) {
    if (!value) return 'Not specified'

    const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(value))

    if (match) {
        return `${match[3]}-${match[2]}-${match[1]}`
    }

    return value
}

function formatAmount(value) {
    const amount = Number(value)

    if (!Number.isFinite(amount)) return value ?? 'Not specified'

    return amount.toLocaleString('en-IN', {
        minimumFractionDigits: 2,
        maximumFractionDigits: 2,
    })
}

function tenderDateValue(value) {
    if (!value) return Number.POSITIVE_INFINITY
    const normalized = String(value).match(/^(\d{4})-(\d{2})-(\d{2})$/)
    const parsed = normalized
        ? new Date(`${normalized[1]}-${normalized[2]}-${normalized[3]}T00:00:00`).getTime()
        : Date.parse(value)
    return Number.isFinite(parsed) ? parsed : Number.POSITIVE_INFINITY
}

function tenderBudgetValue(tender) {
    const value = tender?.estimatedBudget ?? tender?.budget
    if (value == null || String(value).trim() === '') return Number.POSITIVE_INFINITY
    if (typeof value === 'number') return value
    const parsed = Number(String(value ?? '').replace(/[^\d.-]/g, ''))
    return Number.isFinite(parsed) ? parsed : Number.POSITIVE_INFINITY
}

function tenderIdValue(id) {
    const trailingDigits = String(id ?? '').match(/(\d+)$/)
    return trailingDigits ? Number(trailingDigits[1]) : Number.NEGATIVE_INFINITY
}

function DashboardStat({ label, value, detail }) {
    return (
        <article className="dashboard-stat-card">
            <span>{label}</span>
            <strong>{value}</strong>
            <small>{detail}</small>
        </article>
    )
}

function StatusDonut({ title, segments }) {
    const total = segments.reduce((sum, segment) => sum + segment.value, 0)
    let current = 0
    const stops = segments.filter((segment) => segment.value > 0).map((segment) => {
        const start = (current / total) * 100
        current += segment.value
        const end = (current / total) * 100
        return `${segment.color} ${start}% ${end}%`
    })
    const chartStyle = total > 0
        ? { background: `conic-gradient(${stops.join(', ')})` }
        : { background: 'conic-gradient(#e8edf5 0 100%)' }

    return (
        <article className="dashboard-chart-card">
            <h3>{title}</h3>
            <div className="dashboard-chart-content">
                <div className="dashboard-donut" style={chartStyle} role="img"
                     aria-label={total > 0 ? `${title}: ${total} total` : `${title}: no data`}>
                    <div className="dashboard-donut-center">
                        <strong>{total}</strong>
                        <span>{total === 1 ? 'record' : 'records'}</span>
                    </div>
                </div>
                <ul className="dashboard-chart-legend">
                    {segments.map((segment) => (
                        <li key={segment.label}>
                            <span className="dashboard-legend-name">
                                <i style={{ backgroundColor: segment.color }} />{segment.label}
                            </span>
                            <strong>{segment.value}</strong>
                        </li>
                    ))}
                </ul>
            </div>
        </article>
    )
}

function App() {
    const [search, setSearch] = useState('')
    const [mobileMenu, setMobileMenu] = useState(false)
    const [activeTab, setActiveTab] = useState('All Tenders')
    const [tenderStatusFilter, setTenderStatusFilter] = useState('ALL')
    const [tenderSort, setTenderSort] = useState('newest')
    const [tenderPage, setTenderPage] = useState(1)
    const [authMode, setAuthMode] = useState(null)
    const [sessionExpired, setSessionExpired] = useState(false)

    const [loggedInUser, setLoggedInUser] = useState(() => {
        try {
            if (!sessionStorage.getItem('procurexToken')) {
                sessionStorage.removeItem('procurexUser')
                return null
            }
            return JSON.parse(sessionStorage.getItem('procurexUser') || 'null')
        } catch {
            return null
        }
    })

    const [liveTenders, setLiveTenders] = useState([])
    const [tendersLoading, setTendersLoading] = useState(false)
    const [tendersError, setTendersError] = useState('')
    const [refreshKey, setRefreshKey] = useState(0)
    const [officerDashboard, setOfficerDashboard] = useState(null)
    const [officerDashboardLoading, setOfficerDashboardLoading] = useState(false)
    const [officerDashboardError, setOfficerDashboardError] = useState('')

    const [myBids, setMyBids] = useState([])
    const [bidsLoading, setBidsLoading] = useState(false)
    const [bidsError, setBidsError] = useState('')
    const [bidsRefreshKey, setBidsRefreshKey] = useState(0)
    const [editingBidId, setEditingBidId] = useState(null)
    const [bidEditForm, setBidEditForm] = useState({ companyName: '', amount: '' })
    const [bidActionLoadingId, setBidActionLoadingId] = useState(null)
    const [bidActionError, setBidActionError] = useState('')
    const [bidActionSuccess, setBidActionSuccess] = useState('')
    const bidActionInFlight = useRef(false)

    // Notification state
    const [notifications, setNotifications] = useState([])
    const [unreadCount, setUnreadCount] = useState(0)
    const [notificationOpen, setNotificationOpen] = useState(false)
    const [notificationLoading, setNotificationLoading] = useState(false)
    const [notificationError, setNotificationError] = useState('')

    const [selectedTender, setSelectedTender] = useState(null)
    const [tenderDetailsId, setTenderDetailsId] = useState(null)
    const [tenderDetailsLoading, setTenderDetailsLoading] = useState(false)
    const [tenderDetailsError, setTenderDetailsError] = useState('')
    const [tenderDetailsNotFound, setTenderDetailsNotFound] = useState(false)
    const [tenderBidInfoLoading, setTenderBidInfoLoading] = useState(false)
    const [tenderBidInfoError, setTenderBidInfoError] = useState('')
    const [myTenderBids, setMyTenderBids] = useState([])
    const [officerTenderBidStats, setOfficerTenderBidStats] = useState(null)
    const tenderDetailsRequest = useRef(0)

    // Officer bid-management state
    const [selectedBidTender, setSelectedBidTender] = useState(null)
    const [tenderBids, setTenderBids] = useState([])
    const [tenderBidsLoading, setTenderBidsLoading] = useState(false)
    const [tenderBidsError, setTenderBidsError] = useState('')
    const [decisionLoadingId, setDecisionLoadingId] = useState(null)
    const [decisionMessage, setDecisionMessage] = useState('')
    const [bidStatusFilter, setBidStatusFilter] = useState('ALL')
    const [bidSearch, setBidSearch] = useState('')

    // Procurement Officer dashboard state
    const isOfficer = loggedInUser?.role === 'OFFICER'
    const [tenderForm, setTenderForm] = useState({
        title: '',
        description: '',
        department: '',
        estimatedBudget: '',
        deadline: '',
        eligibilityRequirements: '',
    })
    const [tenderSubmitting, setTenderSubmitting] = useState(false)
    const [tenderFormError, setTenderFormError] = useState('')
    const [tenderFormSuccess, setTenderFormSuccess] = useState('')
    const [tenderStatusMessage, setTenderStatusMessage] = useState('')
    const [tenderStatusError, setTenderStatusError] = useState('')
    const [tenderStatusLoadingId, setTenderStatusLoadingId] = useState(null)
    const [editingTender, setEditingTender] = useState(null)
    const [editForm, setEditForm] = useState({
        title: '',
        description: '',
        department: '',
        estimatedBudget: '',
        deadline: '',
        eligibilityRequirements: '',
    })
    const [editSubmitting, setEditSubmitting] = useState(false)
    const [editLoading, setEditLoading] = useState(false)
    const [editError, setEditError] = useState('')
    const [editSuccess, setEditSuccess] = useState('')

    // Bid form state
    const [companyName, setCompanyName] = useState('')
    const [bidAmount, setBidAmount] = useState('')
    const [bidSubmitting, setBidSubmitting] = useState(false)
    const [bidError, setBidError] = useState('')
    const [bidSuccess, setBidSuccess] = useState('')

    const isBidder = loggedInUser?.role === 'BIDDER'

    function canManageBid(bid, tender) {
        const deadline = String(tender?.deadline || '').slice(0, 10)
        const isPending = String(bid.status || 'PENDING').toUpperCase() === 'PENDING'
        return isBidder && isPending && getTenderStatus(tender) === 'OPEN'
            && /^\d{4}-\d{2}-\d{2}$/.test(deadline)
            && deadline >= getLocalDateIso()
    }

    function getTenderStatus(tender) {
        const status = String(tender?.status || 'OPEN').toUpperCase()
        const deadline = String(tender?.deadline || '').slice(0, 10)
        if (status === 'OPEN' && /^\d{4}-\d{2}-\d{2}$/.test(deadline)
                && deadline < getLocalDateIso()) {
            return 'CLOSED'
        }
        return status
    }

    // Live summary counts and filters for the currently selected tender.
    const bidSummary = {
        total: tenderBids.length,
        pending: tenderBids.filter(
            (bid) => String(bid.status || 'PENDING').toUpperCase() === 'PENDING'
        ).length,
        accepted: tenderBids.filter(
            (bid) => String(bid.status || '').toUpperCase() === 'ACCEPTED'
        ).length,
        rejected: tenderBids.filter(
            (bid) => String(bid.status || '').toUpperCase() === 'REJECTED'
        ).length,
    }

    const filteredTenderBids = tenderBids.filter((bid) => {
        const status = String(bid.status || 'PENDING').toUpperCase()
        const matchesStatus = bidStatusFilter === 'ALL' || status === bidStatusFilter
        const searchText = String(bid.id) + ' ' + (bid.bidderName || '')
        const matchesSearch = searchText.toLowerCase().includes(bidSearch.trim().toLowerCase())
        return matchesStatus && matchesSearch
    })

    // Scroll to the bid panel after it has been rendered.
    useEffect(() => {
        if (selectedBidTender) {
            document.getElementById('manage-bids')?.scrollIntoView({ behavior: 'smooth' })
        }
    }, [selectedBidTender])

    useEffect(() => {
        if (selectedTender || tenderDetailsNotFound) {
            document.getElementById('tender-details-page')?.scrollIntoView({ behavior: 'smooth' })
        }
    }, [selectedTender, tenderDetailsNotFound])

    // Load live tenders after login
    useEffect(() => {
        if (!loggedInUser) return undefined

        let cancelled = false

        async function loadTenders() {
            setTendersLoading(true)
            setTendersError('')

            try {
                const data = await getTenders()

                if (!cancelled) {
                    setLiveTenders(Array.isArray(data) ? data : [])
                }
            } catch (error) {
                if (!cancelled) {
                    setTendersError(
                        error.message || 'Unable to load tenders. Please try again.'
                    )
                }
            } finally {
                if (!cancelled) {
                    setTendersLoading(false)
                }
            }
        }

        loadTenders()

        return () => {
            cancelled = true
        }
    }, [loggedInUser, refreshKey])

    // Load aggregate cross-bidder analytics only through the officer endpoint.
    useEffect(() => {
        if (!isOfficer) return undefined

        let cancelled = false
        async function loadOfficerDashboard() {
            setOfficerDashboardLoading(true)
            setOfficerDashboardError('')
            try {
                const data = await getOfficerDashboard()
                if (!cancelled) setOfficerDashboard(data)
            } catch (error) {
                if (!cancelled) {
                    setOfficerDashboard(null)
                    setOfficerDashboardError(error.message || 'Unable to load officer analytics.')
                }
            } finally {
                if (!cancelled) setOfficerDashboardLoading(false)
            }
        }

        loadOfficerDashboard()
        return () => {
            cancelled = true
        }
    }, [isOfficer, loggedInUser, refreshKey])

    // Load bids belonging to the logged-in bidder
    useEffect(() => {
        if (!isBidder) return undefined

        let cancelled = false

        async function loadMyBids() {
            setBidsLoading(true)
            setBidsError('')

            try {
                const data = await getMyBids()

                if (!cancelled) {
                    setMyBids(Array.isArray(data) ? data : [])
                }
            } catch (error) {
                if (!cancelled) {
                    setBidsError(
                        error.message || 'Unable to load your bids. Please try again.'
                    )
                }
            } finally {
                if (!cancelled) {
                    setBidsLoading(false)
                }
            }
        }

        loadMyBids()

        return () => {
            cancelled = true
        }
    }, [loggedInUser, isBidder, bidsRefreshKey])


    // Keep the unread badge current for every authenticated role.
    useEffect(() => {
        if (!loggedInUser) return undefined

        let cancelled = false

        async function refreshUnreadCount() {
            try {
                const countData = await getUnreadCount()
                if (!cancelled) {
                    setUnreadCount(Number(countData?.unreadCount ?? 0))
                }
            } catch (error) {
                if (!cancelled) setNotificationError(error.message || 'Unable to load notifications.')
            }
        }

        refreshUnreadCount()
        const intervalId = window.setInterval(refreshUnreadCount, 30000)

        return () => {
            cancelled = true
            window.clearInterval(intervalId)
        }
    }, [loggedInUser])

    const displayedTenders = loggedInUser ? liveTenders : demoTenders
    const matchingTenders = displayedTenders.filter((tender) => {
        const searchableText = [tender.id, `Tender #${tender.id}`, tender.title, tender.department]
            .filter(Boolean)
            .join(' ')
            .toLowerCase()
        const matchesSearch = searchableText.includes(search.trim().toLowerCase())
        const matchesCategory = Boolean(loggedInUser)
            || activeTab === 'All Tenders'
            || tender.category === activeTab
        return matchesSearch && matchesCategory
    })

    const tenderStatusFilters = [
        { label: 'All', value: 'ALL' },
        { label: 'OPEN', value: 'OPEN' },
        { label: 'CLOSED', value: 'CLOSED' },
        { label: 'AWARDED', value: 'AWARDED' },
    ]
    const tenderStatusCounts = Object.fromEntries(
        tenderStatusFilters.map(({ value }) => [
            value,
            value === 'ALL'
                ? matchingTenders.length
                : matchingTenders.filter((tender) => getTenderStatus(tender) === value).length,
        ])
    )

    const filteredTenders = matchingTenders
        .filter((tender) => tenderStatusFilter === 'ALL'
            || getTenderStatus(tender) === tenderStatusFilter)
        .map((tender, index) => ({ tender, index }))
        .sort((left, right) => {
            let comparison
            if (tenderSort === 'deadline-asc') {
                comparison = tenderDateValue(left.tender.deadline) - tenderDateValue(right.tender.deadline)
            } else if (tenderSort === 'deadline-desc') {
                comparison = tenderDateValue(right.tender.deadline) - tenderDateValue(left.tender.deadline)
            } else if (tenderSort === 'budget-asc') {
                comparison = tenderBudgetValue(left.tender) - tenderBudgetValue(right.tender)
            } else if (tenderSort === 'budget-desc') {
                comparison = tenderBudgetValue(right.tender) - tenderBudgetValue(left.tender)
            } else {
                comparison = tenderIdValue(right.tender.id) - tenderIdValue(left.tender.id)
            }
            return Number.isNaN(comparison) || comparison === 0
                ? left.index - right.index
                : comparison
        })
        .map(({ tender }) => tender)

    const tendersPerPage = 6
    const tenderPageCount = Math.ceil(filteredTenders.length / tendersPerPage)
    const currentTenderPage = Math.min(tenderPage, Math.max(tenderPageCount, 1))
    const paginatedTenders = filteredTenders.slice(
        (currentTenderPage - 1) * tendersPerPage,
        currentTenderPage * tendersPerPage
    )

    function openAuth(mode) {
        setAuthMode(mode)
        setMobileMenu(false)
        window.scrollTo({ top: 0, behavior: 'smooth' })
    }

    function resetBidForm() {
        setCompanyName('')
        setBidAmount('')
        setBidError('')
        setBidSuccess('')
        setBidSubmitting(false)
    }

    async function openTender(tender) {
        if (!loggedInUser) {
            openAuth('login')
            return
        }

        const requestId = ++tenderDetailsRequest.current
        setSelectedTender(tender)
        setTenderDetailsId(tender.id)
        setTenderDetailsLoading(true)
        setTenderDetailsError('')
        setTenderDetailsNotFound(false)
        setTenderBidInfoError('')
        setTenderBidInfoLoading(true)
        setMyTenderBids([])
        setOfficerTenderBidStats(null)
        resetBidForm()

        const loadRoleBidInfo = async () => {
            try {
                if (isBidder) {
                    const bids = await getMyBids()
                    if (tenderDetailsRequest.current === requestId) {
                        setMyTenderBids(bids.filter(
                            (bid) => String(bid.tenderId) === String(tender.id)
                        ))
                    }
                } else if (isOfficer) {
                    const bids = await getBidsForTender(tender.id)
                    if (tenderDetailsRequest.current === requestId) {
                        setOfficerTenderBidStats({
                            total: bids.length,
                            pending: bids.filter((bid) => String(bid.status).toUpperCase() === 'PENDING').length,
                            accepted: bids.filter((bid) => String(bid.status).toUpperCase() === 'ACCEPTED').length,
                            rejected: bids.filter((bid) => String(bid.status).toUpperCase() === 'REJECTED').length,
                        })
                    }
                }
            } catch (error) {
                if (tenderDetailsRequest.current === requestId) {
                    setTenderBidInfoError(error.message || 'Unable to load bid information.')
                }
            } finally {
                if (tenderDetailsRequest.current === requestId) {
                    setTenderBidInfoLoading(false)
                }
            }
        }
        void loadRoleBidInfo()

        try {
            const details = await getTenderById(tender.id)
            if (tenderDetailsRequest.current === requestId) {
                setSelectedTender(details)
            }
        } catch (error) {
            if (tenderDetailsRequest.current === requestId) {
                const message = error.message || 'Unable to load tender details.'
                setTenderDetailsError(message)
                if (message.toLowerCase().includes('tender not found')) {
                    setSelectedTender(null)
                    setTenderDetailsNotFound(true)
                }
            }
        } finally {
            if (tenderDetailsRequest.current === requestId) {
                setTenderDetailsLoading(false)
            }
        }
    }

    function closeTender() {
        tenderDetailsRequest.current += 1
        setSelectedTender(null)
        setTenderDetailsId(null)
        setTenderDetailsLoading(false)
        setTenderDetailsError('')
        setTenderDetailsNotFound(false)
        setTenderBidInfoLoading(false)
        setTenderBidInfoError('')
        setMyTenderBids([])
        setOfficerTenderBidStats(null)
        resetBidForm()
        window.setTimeout(() => {
            document.getElementById('tenders')?.scrollIntoView({ behavior: 'smooth' })
        }, 0)
    }

    function tenderDeadlineMessage(tender) {
        const deadline = String(tender?.deadline || '').slice(0, 10)
        if (!/^\d{4}-\d{2}-\d{2}$/.test(deadline)) return 'Deadline not specified'
        if (deadline < getLocalDateIso()) return 'Deadline passed'
        if (getTenderStatus(tender) === 'AWARDED') return 'Tender awarded'
        if (getTenderStatus(tender) === 'CLOSED') return 'Bidding closed'
        if (deadline === getLocalDateIso()) return 'Closes today'

        const [year, month, day] = deadline.split('-').map(Number)
        const deadlineDate = new Date(year, month - 1, day)
        const today = new Date()
        today.setHours(0, 0, 0, 0)
        const daysRemaining = Math.ceil((deadlineDate.getTime() - today.getTime()) / 86400000)
        return `${daysRemaining} ${daysRemaining === 1 ? 'day' : 'days'} remaining`
    }

    function updateOfficerTenderStats(tenderId, bids) {
        if (!selectedTender || String(selectedTender.id) !== String(tenderId)) return
        setOfficerTenderBidStats({
            total: bids.length,
            pending: bids.filter((bid) => String(bid.status).toUpperCase() === 'PENDING').length,
            accepted: bids.filter((bid) => String(bid.status).toUpperCase() === 'ACCEPTED').length,
            rejected: bids.filter((bid) => String(bid.status).toUpperCase() === 'REJECTED').length,
        })
    }

    async function openManageBids(tender) {
        setSelectedBidTender(tender)
        setTenderBids([])
        setTenderBidsError('')
        setDecisionMessage('')
        setTenderBidsLoading(true)

        try {
            const data = await getBidsForTender(tender.id)
            setTenderBids(data)
            updateOfficerTenderStats(tender.id, data)
        } catch (error) {
            setTenderBidsError(error.message || 'Unable to load bids for this tender.')
        } finally {
            setTenderBidsLoading(false)
        }
    }

    async function refreshTenderBids() {
        if (!selectedBidTender) return
        setTenderBidsLoading(true)
        setTenderBidsError('')
        try {
            const data = await getBidsForTender(selectedBidTender.id)
            setTenderBids(data)
            updateOfficerTenderStats(selectedBidTender.id, data)
        } catch (error) {
            setTenderBidsError(error.message || 'Unable to refresh bids.')
        } finally {
            setTenderBidsLoading(false)
        }
    }

    async function handleBidDecision(bid, status) {
        const action = status === 'ACCEPTED' ? 'accept' : 'reject'
        const confirmed = window.confirm(`Are you sure you want to ${action} bid #${bid.id}?`)
        if (!confirmed) return

        setDecisionLoadingId(bid.id)
        setTenderBidsError('')
        setDecisionMessage('')
        try {
            await decideBid(bid.id, status)
            setDecisionMessage(`Bid #${bid.id} has been ${status.toLowerCase()} successfully.`)
            await refreshTenderBids()
            if (isBidder) {
                setBidsRefreshKey((value) => value + 1)
            }
        } catch (error) {
            setTenderBidsError(error.message || `Unable to ${action} this bid.`)
        } finally {
            setDecisionLoadingId(null)
        }
    }

    async function handleMarkNotificationRead(notificationId) {
        const target = notifications.find((item) => String(item.id) === String(notificationId))
        if (!target || target.read === true || target.isRead === true) return

        setNotificationError('')
        try {
            await markNotificationAsRead(notificationId)
            setNotifications((current) => current.map((item) =>
                String(item.id) === String(notificationId)
                    ? { ...item, read: true, isRead: true }
                    : item
            ))
            setUnreadCount((current) => Math.max(0, current - 1))
        } catch (error) {
            setNotificationError(error.message || 'Unable to update notification.')
        }
    }

    async function refreshNotifications() {
        setNotificationLoading(true)
        setNotificationError('')
        try {
            const [notificationData, countData] = await Promise.all([
                getNotifications(),
                getUnreadCount(),
            ])
            setNotifications(Array.isArray(notificationData) ? notificationData : [])
            setUnreadCount(Number(countData?.unreadCount ?? 0))
        } catch (error) {
            setNotificationError(error.message || 'Unable to load notifications.')
        } finally {
            setNotificationLoading(false)
        }
    }

    function toggleNotifications() {
        const opening = !notificationOpen
        setNotificationOpen(opening)
        if (opening) refreshNotifications()
    }

    async function handleMarkAllNotificationsRead() {
        setNotificationError('')
        try {
            await markAllNotificationsAsRead()
            setNotifications((current) => current.map((item) => ({ ...item, read: true, isRead: true })))
            setUnreadCount(0)
        } catch (error) {
            setNotificationError(error.message || 'Unable to update notifications.')
        }
    }

    const handleLogout = useCallback(() => {
        tenderDetailsRequest.current += 1
        sessionStorage.removeItem('procurexToken')
        sessionStorage.removeItem('procurexUser')

        setLoggedInUser(null)
        setOfficerDashboard(null)
        setOfficerDashboardError('')
        setOfficerDashboardLoading(false)
        setLiveTenders([])
        setTendersLoading(false)
        setMyBids([])
        setBidsLoading(false)
        setEditingBidId(null)
        setBidEditForm({ companyName: '', amount: '' })
        setBidActionLoadingId(null)
        setBidActionError('')
        setBidActionSuccess('')
        bidActionInFlight.current = false
        setNotifications([])
        setUnreadCount(0)
        setNotificationOpen(false)
        setNotificationError('')
        setNotificationLoading(false)
        setSelectedTender(null)
        setTenderDetailsId(null)
        setTenderDetailsLoading(false)
        setTenderDetailsError('')
        setTenderDetailsNotFound(false)
        setTenderBidInfoLoading(false)
        setTenderBidInfoError('')
        setMyTenderBids([])
        setOfficerTenderBidStats(null)
        setSelectedBidTender(null)
        setTenderBids([])
        setTenderBidsError('')
        setDecisionMessage('')
        setDecisionLoadingId(null)
        setBidStatusFilter('ALL')
        setBidSearch('')
        setTenderStatusLoadingId(null)
        setTenderStatusError('')
        setTenderStatusMessage('')
        setEditingTender(null)
        setEditSubmitting(false)
        setEditLoading(false)
        setEditError('')
        setEditSuccess('')
        setAuthMode(null)
        setSessionExpired(false)
        setSearch('')
        setActiveTab('All Tenders')
        setTendersError('')
        setBidsError('')
        setCompanyName('')
        setBidAmount('')
        setBidError('')
        setBidSuccess('')
        setBidSubmitting(false)
    }, [])

    useEffect(() => {
        function handleSessionExpired() {
            handleLogout()
            setSessionExpired(true)
            setAuthMode('login')
        }

        window.addEventListener('procurex:session-expired', handleSessionExpired)
        return () => window.removeEventListener('procurex:session-expired', handleSessionExpired)
    }, [handleLogout])

    function getLocalDateIso() {
        const now = new Date()
        const year = now.getFullYear()
        const month = String(now.getMonth() + 1).padStart(2, '0')
        const day = String(now.getDate()).padStart(2, '0')
        return `${year}-${month}-${day}`
    }

    async function handleCloseTender(tender) {
        if (!isOfficer || tenderStatusLoadingId !== null) return
        if (getTenderStatus(tender) !== 'OPEN') return
        const confirmed = window.confirm(
            `Close tender "${tender.title}"? Bidders will no longer be able to submit, edit, or withdraw bids.`
        )
        if (!confirmed) return

        setTenderStatusLoadingId(tender.id)
        setTenderStatusError('')
        setTenderStatusMessage('')
        try {
            const closed = await closeTenderApi(tender.id)
            setSelectedTender((current) => current && String(current.id) === String(tender.id)
                ? { ...current, ...closed }
                : current)
            setSelectedBidTender((current) => current && String(current.id) === String(tender.id)
                ? { ...current, ...closed }
                : current)
            setTenderStatusMessage(`Tender #${tender.id} closed successfully.`)
            setRefreshKey((value) => value + 1)
        } catch (error) {
            setTenderStatusError(error.message || 'Unable to close this tender.')
        } finally {
            setTenderStatusLoadingId(null)
        }
    }

    async function handleAwardTender(tender, bid) {
        if (!isOfficer || tenderStatusLoadingId !== null) return
        if (getTenderStatus(tender) !== 'CLOSED') return
        const confirmed = window.confirm(
            `Award tender "${tender.title}" to bid #${bid.id} from "${bid.bidderName}"? Other pending bids will be rejected.`
        )
        if (!confirmed) return

        setTenderStatusLoadingId(tender.id)
        setTenderStatusError('')
        setTenderStatusMessage('')
        try {
            const awarded = await awardTender(tender.id, bid.id)
            setSelectedTender((current) => current && String(current.id) === String(tender.id)
                ? { ...current, ...awarded }
                : current)
            setSelectedBidTender((current) => current && String(current.id) === String(tender.id)
                ? { ...current, ...awarded }
                : current)
            setTenderStatusMessage(`Tender #${tender.id} awarded to bid #${bid.id}.`)
            setDecisionMessage(`Tender awarded to bid #${bid.id}.`)
            setRefreshKey((value) => value + 1)
            await refreshTenderBids()
        } catch (error) {
            setTenderStatusError(error.message || 'Unable to award this tender.')
            setTenderBidsError(error.message || 'Unable to award this tender.')
        } finally {
            setTenderStatusLoadingId(null)
        }
    }

    async function handleCreateTender(event) {
        event.preventDefault()
        setTenderFormError('')
        setTenderFormSuccess('')

        const budget = Number(tenderForm.estimatedBudget)
        if (!Number.isFinite(budget) || budget <= 0) {
            setTenderFormError('Enter a budget greater than zero.')
            return
        }
        if (!tenderForm.deadline || tenderForm.deadline <= getLocalDateIso()) {
            setTenderFormError('Choose a deadline later than today.')
            return
        }

        setTenderSubmitting(true)
        try {
            const createdTender = await createTender({
                title: tenderForm.title.trim(),
                description: tenderForm.description.trim(),
                department: tenderForm.department.trim(),
                estimatedBudget: budget,
                deadline: tenderForm.deadline,
                eligibilityRequirements: tenderForm.eligibilityRequirements.trim(),
            })

            setTenderFormSuccess(`Tender #${createdTender.id} created successfully.`)
            setTenderForm({
                title: '',
                description: '',
                department: '',
                estimatedBudget: '',
                deadline: '',
                eligibilityRequirements: '',
            })
            setRefreshKey((value) => value + 1)
        } catch (error) {
            setTenderFormError(error.message || 'Unable to create tender. Please try again.')
        } finally {
            setTenderSubmitting(false)
        }
    }

    async function startEditingTender(tender) {
        setEditingTender(tender)
        setEditError('')
        setEditSuccess('')
        setEditLoading(true)
        document.getElementById('manage-tenders')?.scrollIntoView({ behavior: 'smooth' })

        // Load the selected tender directly from the backend so the edit form
        // never relies on a stale card object or another tender's form values.
        try {
            const latestTender = await getTenderById(tender.id)
            setEditingTender(latestTender)
            setEditForm({
                title: latestTender.title ?? '',
                description: latestTender.description ?? '',
                department: latestTender.department ?? '',
                estimatedBudget: latestTender.estimatedBudget == null
                    ? ''
                    : String(latestTender.estimatedBudget),
                deadline: latestTender.deadline ?? '',
                eligibilityRequirements: latestTender.eligibilityRequirements ?? '',
            })
        } catch (error) {
            setEditError(error.message || 'Unable to load the latest tender details.')
            setEditingTender(null)
        } finally {
            setEditLoading(false)
        }
    }

    function cancelEditingTender() {
        setEditingTender(null)
        setEditError('')
        setEditSuccess('')
    }

    async function handleUpdateTender(event) {
        event.preventDefault()
        setEditError('')
        setEditSuccess('')

        const budget = Number(editForm.estimatedBudget)
        if (!Number.isFinite(budget) || budget <= 0) {
            setEditError('Enter a budget greater than zero.')
            return
        }
        if (!editForm.deadline || editForm.deadline <= getLocalDateIso()) {
            setEditError('Choose a deadline later than today.')
            return
        }

        setEditSubmitting(true)
        try {
            const updated = await updateTender(editingTender.id, {
                title: editForm.title.trim(),
                description: editForm.description.trim(),
                department: editForm.department.trim(),
                estimatedBudget: budget,
                deadline: editForm.deadline,
                eligibilityRequirements: editForm.eligibilityRequirements.trim(),
            })
            setEditSuccess(`Tender #${updated.id ?? editingTender.id} updated successfully.`)
            setEditingTender(null)
            setRefreshKey((value) => value + 1)
        } catch (error) {
            setEditError(error.message || 'Unable to update tender. Please try again.')
        } finally {
            setEditSubmitting(false)
        }
    }

    async function handleDeleteTender(tender) {
        const confirmed = window.confirm(
            `Delete tender "${tender.title}" (ID ${tender.id})? This action cannot be undone.`
        )
        if (!confirmed) return

        setEditError('')
        setEditSuccess('')
        try {
            await deleteTender(tender.id)
            if (String(editingTender?.id) === String(tender.id)) {
                setEditingTender(null)
            }
            setEditSuccess(`Tender #${tender.id} deleted successfully.`)
            setRefreshKey((value) => value + 1)
        } catch (error) {
            setEditError(error.message || 'Unable to delete tender. Please try again.')
        }
    }

    function handleStartEditBid(bid) {
        if (!isBidder || bidActionInFlight.current) return

        const tender = liveTenders.find(
            (item) => String(item.id) === String(bid.tenderId)
        )
        if (!canManageBid(bid, tender)) return

        setBidActionError('')
        setBidActionSuccess('')
        setEditingBidId(bid.id)
        setBidEditForm({
            companyName: bid.bidderName || '',
            amount: String(bid.amount ?? ''),
        })
    }

    function handleCancelEditBid() {
        if (bidActionInFlight.current) return
        setEditingBidId(null)
        setBidEditForm({ companyName: '', amount: '' })
        setBidActionError('')
    }

    async function handleUpdateBid(event, bid) {
        event.preventDefault()
        if (!isBidder || bidActionInFlight.current) return

        const companyNameValue = bidEditForm.companyName.trim()
        const amountValue = Number(bidEditForm.amount)
        if (!companyNameValue) {
            setBidActionError('Enter your company name.')
            return
        }
        if (companyNameValue.length > 150) {
            setBidActionError('Company name must be 150 characters or fewer.')
            return
        }
        if (!Number.isFinite(amountValue) || amountValue < 0.01) {
            setBidActionError('Enter a bid amount of at least ₹0.01.')
            return
        }

        bidActionInFlight.current = true
        setBidActionLoadingId(bid.id)
        setBidActionError('')
        setBidActionSuccess('')
        try {
            await updateBid({
                bidId: bid.id,
                tenderId: Number(bid.tenderId),
                companyName: companyNameValue,
                amount: amountValue,
            })
            setEditingBidId(null)
            setBidEditForm({ companyName: '', amount: '' })
            setBidActionSuccess(`Bid #${bid.id} updated successfully.`)
            setBidsRefreshKey((value) => value + 1)
        } catch (error) {
            setBidActionError(error.message || 'Unable to update this bid.')
        } finally {
            bidActionInFlight.current = false
            setBidActionLoadingId(null)
        }
    }

    async function handleWithdrawBid(bid) {
        if (!isBidder || bidActionInFlight.current) return

        const tender = liveTenders.find(
            (item) => String(item.id) === String(bid.tenderId)
        )
        if (!canManageBid(bid, tender)) return

        const confirmed = window.confirm(
            `Withdraw bid #${bid.id} for "${tender?.title || `Tender #${bid.tenderId}`}"? This cannot be undone.`
        )
        if (!confirmed || bidActionInFlight.current) return

        bidActionInFlight.current = true
        setBidActionLoadingId(bid.id)
        setBidActionError('')
        setBidActionSuccess('')
        try {
            await withdrawBid(bid.id)
            if (String(editingBidId) === String(bid.id)) {
                setEditingBidId(null)
                setBidEditForm({ companyName: '', amount: '' })
            }
            setBidActionSuccess(`Bid #${bid.id} withdrawn successfully.`)
            setBidsRefreshKey((value) => value + 1)
        } catch (error) {
            setBidActionError(error.message || 'Unable to withdraw this bid.')
        } finally {
            bidActionInFlight.current = false
            setBidActionLoadingId(null)
        }
    }

    async function handleSubmitBid(event) {
        event.preventDefault()

        setBidError('')
        setBidSuccess('')

        if (!loggedInUser) {
            setBidError('Please log in before submitting a bid.')
            return
        }

        if (!selectedTender) {
            setBidError('Please select a tender first.')
            return
        }

        if (getTenderStatus(selectedTender) !== 'OPEN') {
            setBidError('This tender is closed and is no longer accepting bids.')
            return
        }

        const tenderId = Number(selectedTender.id)
        const amount = Number(bidAmount)
        const name = companyName.trim()

        if (!Number.isInteger(tenderId) || tenderId <= 0) {
            setBidError(
                'This is a sample tender. Please select a real tender loaded from the backend.'
            )
            return
        }

        if (!name) {
            setBidError('Please enter your company name.')
            return
        }

        if (!bidAmount.trim() || !Number.isFinite(amount) || amount <= 0) {
            setBidError('Please enter a valid bid amount greater than zero.')
            return
        }

        setBidSubmitting(true)

        try {
            const submittedBid = await submitBid({
                tenderId,
                companyName: name,
                amount,
            })

            setBidSuccess('Your bid was submitted successfully!')
            setBidAmount('')

            // Refresh My Bids after a successful submission.
            if (isBidder) {
                setMyTenderBids((current) => [submittedBid, ...current])
                setBidsRefreshKey((value) => value + 1)
            }
        } catch (error) {
            setBidError(
                error.message || 'Unable to submit your bid. Please try again.'
            )
        } finally {
            setBidSubmitting(false)
        }
    }

    const dashboardBidSource = isOfficer ? [] : myBids
    const bidderBidCounts = {
        total: dashboardBidSource.length,
        pending: dashboardBidSource.filter((bid) => String(bid.status).toUpperCase() === 'PENDING').length,
        accepted: dashboardBidSource.filter((bid) => String(bid.status).toUpperCase() === 'ACCEPTED').length,
        rejected: dashboardBidSource.filter((bid) => String(bid.status).toUpperCase() === 'REJECTED').length,
    }
    const bidderTenderLookup = new Map(liveTenders.map((tender) => [String(tender.id), tender]))
    const bidderRecentBids = [...dashboardBidSource]
        .sort((left, right) => tenderIdValue(right.id) - tenderIdValue(left.id))
        .slice(0, 5)
    const openTenderOpportunities = liveTenders.filter((tender) =>
        getTenderStatus(tender) === 'OPEN'
        && String(tender.deadline || '').slice(0, 10) >= getLocalDateIso())
    const bidderDepartmentPreferences = new Map()
    dashboardBidSource.forEach((bid) => {
        const tender = bidderTenderLookup.get(String(bid.tenderId))
        if (tender?.department) {
            bidderDepartmentPreferences.set(
                tender.department,
                (bidderDepartmentPreferences.get(tender.department) || 0) + 1
            )
        }
    })
    const recommendedTenders = [...openTenderOpportunities]
        .sort((left, right) => {
            const preferenceDifference = (bidderDepartmentPreferences.get(right.department) || 0)
                - (bidderDepartmentPreferences.get(left.department) || 0)
            return preferenceDifference || tenderDateValue(left.deadline) - tenderDateValue(right.deadline)
        })
        .slice(0, 4)
    const upcomingBidderDeadlines = [...openTenderOpportunities]
        .sort((left, right) => tenderDateValue(left.deadline) - tenderDateValue(right.deadline))
        .slice(0, 4)
    const officerDashboardBusy = officerDashboardLoading || (!officerDashboard && !officerDashboardError)
    const roleDashboardLoading = isOfficer
        ? officerDashboardBusy
        : tendersLoading || bidsLoading
    const roleDashboardError = isOfficer
        ? officerDashboardError
        : (bidsError || tendersError)

    if (authMode) {
        return (
            <div className="app-shell">
                <AuthForm
                    key={authMode}
                    initialMode={authMode}
                    sessionExpired={sessionExpired}
                    onClose={() => setAuthMode(null)}
                    onSuccess={(data) => {
                        const user = {
                            userId: data.userId,
                            email: data.email,
                            role: data.role,
                        }

                        tenderDetailsRequest.current += 1
                        setSelectedTender(null)
                        setTenderDetailsId(null)
                        setMyTenderBids([])
                        setOfficerTenderBidStats(null)
                        setTenderBidInfoError('')
                        setTenderBidInfoLoading(false)
                        setOfficerDashboard(null)
                        setOfficerDashboardError('')
                        setOfficerDashboardLoading(false)
                        setSessionExpired(false)
                        sessionStorage.setItem('procurexUser', JSON.stringify(user))
                        setLoggedInUser(user)
                        setAuthMode(null)
                    }}
                />
            </div>
        )
    }

    return (
        <div className="app-shell">
            <header className="navbar">
                <a className="brand" href="#home" aria-label="ProcureX home">
          <span className="brand-icon">
            <Gavel size={23} />
          </span>
                    <span>
            Procure<span className="brand-accent">X</span>
          </span>
                </a>

                <button
                    className="mobile-toggle"
                    onClick={() => setMobileMenu(!mobileMenu)}
                    aria-label="Toggle navigation"
                    aria-expanded={mobileMenu}
                >
                    {mobileMenu ? <X /> : <Menu />}
                </button>

                <nav className={mobileMenu ? 'nav-links nav-open' : 'nav-links'}>
                    <a href="#home" onClick={() => setMobileMenu(false)}>
                        Home
                    </a>

                    <a href="#tenders" onClick={() => setMobileMenu(false)}>
                        Browse Tenders
                    </a>

                    {loggedInUser && (
                        <a href="#role-dashboard" onClick={() => setMobileMenu(false)}>
                            Dashboard
                        </a>
                    )}

                    {isBidder && (
                        <a href="#my-bids" onClick={() => setMobileMenu(false)}>
                            My Bids
                        </a>
                    )}

                    <a href="#how-it-works" onClick={() => setMobileMenu(false)}>
                        How It Works
                    </a>

                    <a href="#about" onClick={() => setMobileMenu(false)}>
                        About
                    </a>
                </nav>

                <div className="nav-actions">
                    {loggedInUser ? (
                        <>
                            <span className="nav-user">{loggedInUser.email}</span>

                            <div className="notification-menu">
                                    <button
                                        type="button"
                                        className="btn btn-outline notification-bell"
                                        aria-label={`Notifications, ${unreadCount} unread`}
                                        aria-expanded={notificationOpen}
                                        aria-controls="notification-dropdown"
                                        onClick={toggleNotifications}
                                    >
                                        <Bell size={19} />
                                        {unreadCount > 0 && (
                                            <span className="notification-count">
                                                {unreadCount > 99 ? '99+' : unreadCount}
                                            </span>
                                        )}
                                    </button>

                                    {notificationOpen && (
                                        <div id="notification-dropdown" className="notification-dropdown" role="dialog" aria-label="Notifications">
                                            <div className="notification-dropdown-header">
                                                <strong>Notifications</strong>
                                                {notifications.some((item) => item.read !== true && item.isRead !== true) && (
                                                    <button type="button" className="notification-mark-all" onClick={handleMarkAllNotificationsRead}>
                                                        Mark all as read
                                                    </button>
                                                )}
                                            </div>

                                            {notificationLoading && <p className="notification-state" role="status">Loading notifications...</p>}
                                            {notificationError && <p className="notification-state notification-error" role="alert">{notificationError}</p>}
                                            {!notificationLoading && notifications.length === 0 && !notificationError && (
                                                <p className="notification-state">You have no notifications yet.</p>
                                            )}

                                            <div className="notification-list">
                                                {notifications.map((item) => {
                                                    const isRead = item.read === true || item.isRead === true
                                                    return (
                                                        <div key={item.id} className={`notification-item${isRead ? '' : ' notification-item-unread'}`}>
                                                            <div className="notification-item-content">
                                                                <p className="notification-item-message">
                                                                    {item.message || 'You have a new notification.'}
                                                                </p>
                                                                <small className="notification-item-date">
                                                                    {item.createdAt ? new Date(item.createdAt).toLocaleString() : ''}
                                                                </small>
                                                            </div>
                                                            {!isRead && (
                                                                <button type="button" className="notification-read-button" title="Mark as read" aria-label={`Mark notification ${item.id} as read`} onClick={() => handleMarkNotificationRead(item.id)}>
                                                                    <Check size={15} />
                                                                </button>
                                                            )}
                                                        </div>
                                                    )
                                                })}
                                            </div>
                                        </div>
                                    )}
                            </div>

                            <button className="btn btn-outline" onClick={handleLogout}>
                                Log out
                            </button>
                        </>
                    ) : (
                        <>
                            <button
                                className="btn btn-outline"
                                onClick={() => openAuth('login')}
                            >
                                Log in
                            </button>

                            <button
                                className="btn btn-primary"
                                onClick={() => openAuth('register')}
                            >
                                Get Started <ArrowRight size={16} />
                            </button>
                        </>
                    )}
                </div>
            </header>

            <main>
                {isOfficer && (
                    <section className="tenders-section" id="officer-dashboard">
                        <div className="section-heading">
                            <div>
                                <div className="eyebrow">PROCUREMENT MANAGEMENT</div>
                                <h2>Create a <span>new tender.</span></h2>
                                <p>Publish a procurement opportunity for eligible bidders.</p>
                            </div>
                        </div>

                        <form className="bid-form" onSubmit={handleCreateTender}>
                            <div className="bid-form-group">
                                <label htmlFor="tenderTitle">Tender title</label>
                                <input id="tenderTitle" value={tenderForm.title}
                                       onChange={(event) => setTenderForm({ ...tenderForm, title: event.target.value })}
                                       maxLength={255} required />
                            </div>

                            <div className="bid-form-group">
                                <label htmlFor="tenderDescription">Description</label>
                                <textarea id="tenderDescription" value={tenderForm.description}
                                          onChange={(event) => setTenderForm({ ...tenderForm, description: event.target.value })}
                                          maxLength={2000} rows={3} required />
                            </div>

                            <div className="bid-form-group">
                                <label htmlFor="tenderDepartment">Department</label>
                                <input id="tenderDepartment" value={tenderForm.department}
                                       onChange={(event) => setTenderForm({ ...tenderForm, department: event.target.value })}
                                       maxLength={255} required />
                            </div>

                            <div className="bid-form-group">
                                <label htmlFor="tenderBudget">Estimated budget (₹)</label>
                                <input id="tenderBudget" type="number" min="0.01" step="0.01"
                                       value={tenderForm.estimatedBudget}
                                       onChange={(event) => setTenderForm({ ...tenderForm, estimatedBudget: event.target.value })}
                                       required />
                            </div>

                            <div className="bid-form-group">
                                <label htmlFor="tenderDeadline">Submission deadline</label>
                                <input id="tenderDeadline" type="date" min={getLocalDateIso()}
                                       value={tenderForm.deadline}
                                       onChange={(event) => setTenderForm({ ...tenderForm, deadline: event.target.value })}
                                       required />
                            </div>

                            <div className="bid-form-group">
                                <label htmlFor="tenderEligibility">Eligibility requirements</label>
                                <textarea id="tenderEligibility" value={tenderForm.eligibilityRequirements}
                                          onChange={(event) => setTenderForm({ ...tenderForm, eligibilityRequirements: event.target.value })}
                                          maxLength={2000} rows={3} required />
                            </div>

                            {tenderFormError && <p className="bid-error" role="alert">{tenderFormError}</p>}
                            {tenderFormSuccess && <p className="bid-success" role="status">{tenderFormSuccess}</p>}

                            <button className="btn btn-primary" type="submit" disabled={tenderSubmitting}>
                                {tenderSubmitting ? 'Creating tender...' : 'Create Tender'}
                            </button>
                        </form>
                    </section>
                )}

                {isOfficer && (
                    <section className="tenders-section" id="manage-tenders">
                        <div className="section-heading">
                            <div>
                                <div className="eyebrow">OFFICER WORKSPACE</div>
                                <h2>Manage <span>tenders.</span></h2>
                                <p>Edit tender details or remove a tender from ProcureX.</p>
                            </div>
                            <button
                                className="btn btn-outline"
                                onClick={() => setRefreshKey((value) => value + 1)}
                                disabled={tendersLoading}
                            >
                                <RefreshCw size={16} />
                                {tendersLoading ? 'Loading...' : 'Refresh'}
                            </button>
                        </div>

                        {editSuccess && <p className="bid-success" role="status">{editSuccess}</p>}
                        {editError && <p className="bid-error" role="alert">{editError}</p>}

                        {editingTender && (
                            <form className="bid-form" onSubmit={handleUpdateTender}>
                                <h3>Edit Tender #{editingTender.id}</h3>
                                <div className="bid-form-group">
                                    <label htmlFor="editTenderTitle">Tender title</label>
                                    <input id="editTenderTitle" value={editForm.title}
                                           onChange={(event) => setEditForm({ ...editForm, title: event.target.value })}
                                           maxLength={255} required />
                                </div>
                                <div className="bid-form-group">
                                    <label htmlFor="editTenderDescription">Description</label>
                                    <textarea id="editTenderDescription" value={editForm.description}
                                              onChange={(event) => setEditForm({ ...editForm, description: event.target.value })}
                                              maxLength={2000} rows={3} required />
                                </div>
                                <div className="bid-form-group">
                                    <label htmlFor="editTenderDepartment">Department</label>
                                    <input id="editTenderDepartment" value={editForm.department}
                                           onChange={(event) => setEditForm({ ...editForm, department: event.target.value })}
                                           maxLength={255} required />
                                </div>
                                <div className="bid-form-group">
                                    <label htmlFor="editTenderBudget">Estimated budget (₹)</label>
                                    <input id="editTenderBudget" type="number" min="0.01" step="0.01"
                                           value={editForm.estimatedBudget}
                                           onChange={(event) => setEditForm({ ...editForm, estimatedBudget: event.target.value })}
                                           required />
                                </div>
                                <div className="bid-form-group">
                                    <label htmlFor="editTenderDeadline">Submission deadline</label>
                                    <input id="editTenderDeadline" type="date" min={getLocalDateIso()}
                                           value={editForm.deadline}
                                           onChange={(event) => setEditForm({ ...editForm, deadline: event.target.value })}
                                           required />
                                </div>
                                <div className="bid-form-group">
                                    <label htmlFor="editTenderEligibility">Eligibility requirements</label>
                                    <textarea id="editTenderEligibility" value={editForm.eligibilityRequirements}
                                              onChange={(event) => setEditForm({ ...editForm, eligibilityRequirements: event.target.value })}
                                              maxLength={2000} rows={3} required />
                                </div>
                                {editError && <p className="bid-error" role="alert">{editError}</p>}
                                <div className="hero-actions">
                                    <button className="btn btn-primary" type="submit" disabled={editSubmitting || editLoading}>
                                        {editLoading ? 'Loading tender...' : editSubmitting ? 'Saving changes...' : 'Save changes'}
                                    </button>
                                    <button className="btn btn-outline" type="button" onClick={cancelEditingTender}>
                                        Cancel
                                    </button>
                                </div>
                            </form>
                        )}

                        {!tendersLoading && !tendersError && liveTenders.length === 0 && (
                            <div className="empty-state">
                                <p>No tenders are available to manage yet.</p>
                            </div>
                        )}
                    </section>
                )}

                {/* Officer bid management */}
                {isOfficer && selectedBidTender && (
                    <section className="tenders-section" id="manage-bids">
                        <div className="section-heading">
                            <div>
                                <div className="eyebrow">OFFICER WORKSPACE</div>
                                <h2>Manage <span>bids.</span></h2>
                                <p>
                                    {selectedBidTender.title} · Tender #{selectedBidTender.id}
                                </p>
                            </div>
                            <div className="hero-actions">
                                <button
                                    className="btn btn-outline"
                                    type="button"
                                    onClick={refreshTenderBids}
                                    disabled={tenderBidsLoading}
                                >
                                    <RefreshCw size={16} />
                                    {tenderBidsLoading ? 'Refreshing...' : 'Refresh bids'}
                                </button>
                                <button
                                    className="btn btn-outline"
                                    type="button"
                                    onClick={() => {
                                        setSelectedBidTender(null)
                                        setTenderBids([])
                                        setTenderBidsError('')
                                        setDecisionMessage('')
                                    }}
                                >
                                    Close
                                </button>
                            </div>
                        </div>

                        {decisionMessage && <p className="bid-success" role="status">{decisionMessage}</p>}

                        {!tenderBidsLoading && !tenderBidsError && tenderBids.length > 0 && (
                            <>
                                <div className="bid-summary-grid">
                                    {[
                                        { label: 'Total Bids', value: bidSummary.total },
                                        { label: 'Pending', value: bidSummary.pending },
                                        { label: 'Accepted', value: bidSummary.accepted },
                                        { label: 'Rejected', value: bidSummary.rejected },
                                    ].map((item) => (
                                        <div className="bid-summary-card" key={item.label}>
                                            <span>{item.label}</span>
                                            <strong>{item.value}</strong>
                                        </div>
                                    ))}
                                </div>

                                <div className="bid-filter-toolbar">
                                    <div className="filter-tabs" role="group" aria-label="Filter bids by status">
                                        {[
                                            { label: 'All', value: 'ALL' },
                                            { label: 'Pending', value: 'PENDING' },
                                            { label: 'Accepted', value: 'ACCEPTED' },
                                            { label: 'Rejected', value: 'REJECTED' },
                                        ].map((filter) => (
                                            <button
                                                key={filter.value}
                                                type="button"
                                                className={bidStatusFilter === filter.value ? 'filter-tab active' : 'filter-tab'}
                                                onClick={() => setBidStatusFilter(filter.value)}
                                            >
                                                {filter.label} ({filter.value === 'ALL'
                                                ? bidSummary.total
                                                : bidSummary[filter.value.toLowerCase()]})
                                            </button>
                                        ))}
                                    </div>

                                    <input
                                        className="bid-search-input"
                                        type="search"
                                        value={bidSearch}
                                        onChange={(event) => setBidSearch(event.target.value)}
                                        placeholder="Search bidder or bid ID..."
                                        aria-label="Search bids by bidder name or bid ID"
                                    />
                                </div>
                            </>
                        )}

                        {tenderBidsError && <p className="bid-error" role="alert">{tenderBidsError}</p>}
                        {tenderBidsLoading && <p role="status">Loading bids...</p>}

                        {!tenderBidsLoading && !tenderBidsError && tenderBids.length === 0 && (
                            <div className="empty-state">
                                <Users size={30} />
                                <h3>No bids received yet</h3>
                                <p>Bids submitted for this tender will appear here.</p>
                            </div>
                        )}

                        {!tenderBidsLoading && tenderBids.length > 0 && (
                            <div className="tender-grid">
                                {filteredTenderBids.length === 0 && (
                                    <div className="empty-state">
                                        <Users size={30} />
                                        <h3>No matching bids</h3>
                                        <p>Try another status filter or search term.</p>
                                    </div>
                                )}
                                {filteredTenderBids.map((bid) => {
                                    const index = tenderBids.findIndex((item) => item.id === bid.id)
                                    const status = String(bid.status || 'PENDING').toUpperCase()
                                    const hasAcceptedBid = tenderBids.some(
                                        (item) => String(item.status).toUpperCase() === 'ACCEPTED'
                                    )
                                    const isPending = status === 'PENDING'
                                    const isClosed = getTenderStatus(selectedBidTender) === 'CLOSED'

                                    return (
                                        <article className="tender-card" key={bid.id}>
                                            <div className="tender-card-top">
                                                <span className="tender-category">Bid #{bid.id}</span>
                                                <span className="open-badge">
                                                    <span /> {status}
                                                </span>
                                            </div>
                                            <small className="tender-id">Rank #{index + 1} · Lowest amount first</small>
                                            <h3>{bid.bidderName || 'Unnamed bidder'}</h3>
                                            <div className="tender-card-divider" />
                                            <div className="tender-meta">
                                                <div>
                                                    <span>Bid amount</span>
                                                    <strong>
                                                        <IndianRupee size={15} />
                                                        {formatAmount(bid.amount)}
                                                    </strong>
                                                </div>
                                                <div>
                                                    <span>Tender ID</span>
                                                    <strong>#{bid.tenderId}</strong>
                                                </div>
                                            </div>
                                            {isClosed && (isPending || status === 'ACCEPTED') && (
                                                <div className="hero-actions" style={{ marginTop: '14px' }}>
                                                    <button className="btn btn-primary" type="button" onClick={() => handleAwardTender(selectedBidTender, bid)} disabled={tenderStatusLoadingId !== null}>
                                                        {tenderStatusLoadingId === selectedBidTender.id ? 'Awarding...' : 'Award to this bid'}
                                                    </button>
                                                </div>
                                            )}
                                            {isPending && !hasAcceptedBid && (
                                                <div className="hero-actions" style={{ marginTop: '14px' }}>
                                                    <button
                                                        className="btn btn-primary"
                                                        type="button"
                                                        disabled={decisionLoadingId !== null}
                                                        onClick={() => handleBidDecision(bid, 'ACCEPTED')}
                                                    >
                                                        {decisionLoadingId === bid.id ? 'Saving...' : 'Accept'}
                                                    </button>
                                                    <button
                                                        className="btn btn-outline"
                                                        type="button"
                                                        disabled={decisionLoadingId !== null}
                                                        onClick={() => handleBidDecision(bid, 'REJECTED')}
                                                    >
                                                        {decisionLoadingId === bid.id ? 'Saving...' : 'Reject'}
                                                    </button>
                                                </div>
                                            )}
                                            {isPending && hasAcceptedBid && (
                                                <p className="department">Another bid has already been accepted for this tender.</p>
                                            )}
                                        </article>
                                    )
                                })}
                            </div>
                        )}
                    </section>
                )}

                {/* Hero section */}
                <section className="hero-section" id="home">
                    <div className="hero-content">
                        <div className="eyebrow">
                            <ShieldCheck size={16} />
                            <span>TRANSPARENT. SIMPLE. TRUSTED.</span>
                        </div>

                        <h1>
                            Procurement made
                            <br />
                            <span>simple &amp; transparent.</span>
                        </h1>

                        <p className="hero-description">
                            Discover opportunities, publish tenders, and connect with the
                            right partners. One platform for smarter procurement.
                        </p>

                        <div className="hero-actions">
                            <a className="btn btn-primary btn-large" href="#tenders">
                                Explore Tenders <ArrowRight size={18} />
                            </a>

                            <a
                                className="btn btn-outline btn-large"
                                href="#how-it-works"
                            >
                                How It Works
                            </a>
                        </div>

                        <div className="hero-trust">
              <span>
                <CheckCircle2 size={16} /> Easy to use
              </span>
                            <span>
                <CheckCircle2 size={16} /> Secure access
              </span>
                            <span>
                <CheckCircle2 size={16} /> Transparent process
              </span>
                        </div>
                    </div>

                    <div className="hero-visual">
                        <div className="visual-glow" />

                        <div className="dashboard-preview">
                            <div className="preview-topbar">
                                <div className="preview-dots">
                                    <i />
                                    <i />
                                    <i />
                                </div>

                                <span>ProcureX Workspace</span>
                                <ShieldCheck size={18} />
                            </div>

                            <div className="preview-body">
                                <div className="preview-welcome">
                                    <div>
                                        <small>YOUR PROCUREMENT HUB</small>
                                        <h3>Opportunities await.</h3>
                                    </div>

                                    <span className="preview-avatar">
                    <Building2 size={21} />
                  </span>
                                </div>

                                <div className="preview-stats">
                                    <div className="preview-stat">
                                        <span>Open tenders</span>
                                        <strong>
                                            {loggedInUser
                                                ? liveTenders.filter((tender) => getTenderStatus(tender) === 'OPEN').length
                                                : '—'}
                                        </strong>
                                        <small>{loggedInUser ? 'Currently accepting bids' : 'Sign in for live totals'}</small>
                                    </div>

                                    <div className="preview-stat">
                                        <span>My bids</span>
                                        <strong>{isBidder ? myBids.length : '—'}</strong>
                                        <small>Submitted bids</small>
                                    </div>
                                </div>

                                <div className="preview-label">
                                    {loggedInUser ? 'RECENT OPPORTUNITIES' : 'SAMPLE OPPORTUNITIES'}
                                </div>

                                {(loggedInUser
                                        ? liveTenders.slice(0, 2)
                                        : demoTenders.slice(0, 2)
                                ).map((tender) => (
                                    <div className="preview-tender" key={tender.id}>
                    <span className="mini-file">
                      <FileText size={18} />
                    </span>

                                        <div>
                                            <strong>{tender.title}</strong>
                                            <small>
                                                {tender.category || 'Tender opportunity'}
                                            </small>
                                        </div>

                                        <span className="mini-status">Open</span>
                                    </div>
                                ))}
                            </div>
                        </div>

                        <div className="floating-card floating-secure">
              <span className="floating-icon">
                <ShieldCheck size={21} />
              </span>

                            <div>
                                <strong>Secure by design</strong>
                                <small>Role-based access</small>
                            </div>
                        </div>

                        <div className="floating-card floating-live">
                            <span className="live-dot" />

                            <div>
                                <strong>One connected platform</strong>
                                <small>Officers &amp; bidders</small>
                            </div>
                        </div>
                    </div>
                </section>

                {/* Platform statistics */}
                <section className="stats-strip" id="about">
                    <div className="stat-item">
            <span className="stat-icon">
              <FileText />
            </span>
                        <div>
                            <strong>Live opportunities</strong>
                            <span>From your backend</span>
                        </div>
                    </div>

                    <div className="stat-item">
            <span className="stat-icon">
              <Users />
            </span>
                        <div>
                            <strong>Two user roles</strong>
                            <span>Officers &amp; bidders</span>
                        </div>
                    </div>

                    <div className="stat-item">
            <span className="stat-icon">
              <ShieldCheck />
            </span>
                        <div>
                            <strong>Secure access</strong>
                            <span>Protected accounts</span>
                        </div>
                    </div>

                    <div className="stat-item">
            <span className="stat-icon">
              <Gavel />
            </span>
                        <div>
                            <strong>Clear process</strong>
                            <span>From tender to bid</span>
                        </div>
                    </div>
                </section>

                {loggedInUser && !selectedTender && !tenderDetailsNotFound && (
                    <section className="role-dashboard" id="role-dashboard" aria-labelledby="role-dashboard-title">
                        <div className="role-dashboard-header">
                            <div>
                                <div className="eyebrow">{isOfficer ? 'OFFICER ANALYTICS' : 'YOUR PROCUREMENT ACTIVITY'}</div>
                                <h2 id="role-dashboard-title">
                                    {isOfficer ? 'Procurement overview.' : 'Your dashboard.'}
                                </h2>
                                <p>{isOfficer
                                    ? 'Current tender and bid totals from ProcureX records.'
                                    : 'A private view of your submitted bids and open opportunities.'}</p>
                            </div>
                            <div className="role-dashboard-actions">
                                <button
                                    className="btn btn-outline"
                                    type="button"
                                    onClick={() => {
                                        setRefreshKey((value) => value + 1)
                                        if (isBidder) setBidsRefreshKey((value) => value + 1)
                                    }}
                                    disabled={roleDashboardLoading}
                                >
                                    <RefreshCw size={16} />
                                    {roleDashboardLoading ? 'Refreshing...' : 'Refresh dashboard'}
                                </button>
                                {isOfficer ? (
                                    <>
                                        <a className="btn btn-primary" href="#officer-dashboard">Create Tender</a>
                                        <a className="btn btn-outline" href="#tenders">Browse Tenders</a>
                                        <a className="btn btn-outline" href="#manage-tenders">Manage Bids</a>
                                    </>
                                ) : (
                                    <>
                                        <a className="btn btn-primary" href="#my-bids">My Bids</a>
                                        <a className="btn btn-outline" href="#tenders">Browse Tenders</a>
                                    </>
                                )}
                            </div>
                        </div>

                        {roleDashboardLoading && (
                            <div className="dashboard-state" role="status">Loading your dashboard data…</div>
                        )}
                        {roleDashboardError && (
                            <div className="dashboard-state dashboard-state-error" role="alert">
                                <p>{roleDashboardError}</p>
                                <button className="btn btn-outline" type="button" onClick={() => {
                                    setRefreshKey((value) => value + 1)
                                    if (isBidder) setBidsRefreshKey((value) => value + 1)
                                }}>Try again</button>
                            </div>
                        )}

                        {!roleDashboardLoading && !roleDashboardError && isOfficer && officerDashboard && (
                            <>
                                <div className="dashboard-stat-grid dashboard-stat-grid-officer">
                                    <DashboardStat label="Total tenders" value={officerDashboard.totalTenders} detail="All recorded tenders" />
                                    <DashboardStat label="Open tenders" value={officerDashboard.openTenders} detail="Accepting bids" />
                                    <DashboardStat label="Closed tenders" value={officerDashboard.closedTenders} detail="No longer accepting bids" />
                                    <DashboardStat label="Awarded tenders" value={officerDashboard.awardedTenders} detail="Award decision recorded" />
                                    <DashboardStat label="Total bids" value={officerDashboard.totalBids} detail="Across all tenders" />
                                    <DashboardStat label="Pending bids" value={officerDashboard.pendingBids} detail="Awaiting decision" />
                                    <DashboardStat label="Accepted bids" value={officerDashboard.acceptedBids} detail="Accepted by officers" />
                                    <DashboardStat label="Rejected bids" value={officerDashboard.rejectedBids} detail="Rejected by officers" />
                                </div>

                                <div className="dashboard-chart-grid">
                                    <StatusDonut title="Tender status distribution" segments={[
                                        { label: 'Open', value: officerDashboard.openTenders, color: '#16a765' },
                                        { label: 'Closed', value: officerDashboard.closedTenders, color: '#e2a42d' },
                                        { label: 'Awarded', value: officerDashboard.awardedTenders, color: '#3157d5' },
                                    ]} />
                                    <StatusDonut title="Bid decision distribution" segments={[
                                        { label: 'Pending', value: officerDashboard.pendingBids, color: '#e2a42d' },
                                        { label: 'Accepted', value: officerDashboard.acceptedBids, color: '#16a765' },
                                        { label: 'Rejected', value: officerDashboard.rejectedBids, color: '#d9485f' },
                                    ]} />
                                </div>

                                <div className="dashboard-content-grid">
                                    <article className="dashboard-list-card">
                                        <div className="dashboard-card-heading">
                                            <div><h3>Recent tender activity</h3><p>Latest tender records by ID; this data model has no activity timestamps.</p></div>
                                            <a href="#tenders">Browse <ArrowRight size={15} /></a>
                                        </div>
                                        {officerDashboard.recentTenderActivity?.length ? (
                                            <ul className="dashboard-record-list">
                                                {officerDashboard.recentTenderActivity.map((tender) => (
                                                    <li key={tender.id}>
                                                        <div><strong>{tender.title}</strong><small>#{tender.id} · {tender.department}</small></div>
                                                        <span className={`tender-status-badge dashboard-status-${String(tender.status).toLowerCase()}`}>{tender.status}</span>
                                                    </li>
                                                ))}
                                            </ul>
                                        ) : <p className="dashboard-empty">No tenders have been recorded yet.</p>}
                                    </article>

                                    <article className="dashboard-list-card">
                                        <div className="dashboard-card-heading">
                                            <div><h3>Upcoming tender deadlines</h3><p>Open tenders ordered by closing date.</p></div>
                                            <a href="#tenders">View all <ArrowRight size={15} /></a>
                                        </div>
                                        {officerDashboard.upcomingDeadlines?.length ? (
                                            <ul className="dashboard-record-list">
                                                {officerDashboard.upcomingDeadlines.map((tender) => (
                                                    <li key={tender.id}>
                                                        <div><strong>{tender.title}</strong><small>#{tender.id} · {tender.department}</small></div>
                                                        <time dateTime={tender.deadline}>{formatDeadline(tender.deadline)}</time>
                                                    </li>
                                                ))}
                                            </ul>
                                        ) : <p className="dashboard-empty">No upcoming open-tender deadlines.</p>}
                                    </article>
                                </div>
                            </>
                        )}

                        {!roleDashboardLoading && !roleDashboardError && isBidder && (
                            <>
                                <div className="dashboard-stat-grid dashboard-stat-grid-bidder">
                                    <DashboardStat label="My submitted bids" value={bidderBidCounts.total} detail="Your bids only" />
                                    <DashboardStat label="Pending" value={bidderBidCounts.pending} detail="Awaiting a decision" />
                                    <DashboardStat label="Accepted" value={bidderBidCounts.accepted} detail="Accepted bids" />
                                    <DashboardStat label="Rejected" value={bidderBidCounts.rejected} detail="Rejected bids" />
                                </div>

                                <div className="dashboard-chart-grid dashboard-chart-grid-bidder">
                                    <StatusDonut title="My bid status distribution" segments={[
                                        { label: 'Pending', value: bidderBidCounts.pending, color: '#e2a42d' },
                                        { label: 'Accepted', value: bidderBidCounts.accepted, color: '#16a765' },
                                        { label: 'Rejected', value: bidderBidCounts.rejected, color: '#d9485f' },
                                    ]} />
                                    <article className="dashboard-list-card dashboard-recommendation-card">
                                        <div className="dashboard-card-heading">
                                            <div><h3>Recommended open tenders</h3><p>{bidderDepartmentPreferences.size
                                                ? 'Prioritizing departments you have bid in before.'
                                                : 'Open opportunities with the nearest deadlines.'}</p></div>
                                            <a href="#tenders">Browse <ArrowRight size={15} /></a>
                                        </div>
                                        {recommendedTenders.length ? (
                                            <ul className="dashboard-record-list">
                                                {recommendedTenders.map((tender) => (
                                                    <li key={tender.id}>
                                                        <div><strong>{tender.title}</strong><small>#{tender.id} · {tender.department}</small></div>
                                                        <time dateTime={tender.deadline}>{formatDeadline(tender.deadline)}</time>
                                                    </li>
                                                ))}
                                            </ul>
                                        ) : <p className="dashboard-empty">No open tenders are currently available.</p>}
                                    </article>
                                </div>

                                <div className="dashboard-content-grid dashboard-bidder-lists">
                                    <article className="dashboard-list-card">
                                        <div className="dashboard-card-heading">
                                            <div><h3>My recent bid activity</h3><p>Your latest bid records, ordered by bid ID; submission timestamps are not stored.</p></div>
                                            <a href="#my-bids">My Bids <ArrowRight size={15} /></a>
                                        </div>
                                        {bidderRecentBids.length ? (
                                            <ul className="dashboard-record-list">
                                                {bidderRecentBids.map((bid) => (
                                                    <li key={bid.id}>
                                                        <div><strong>{bidderTenderLookup.get(String(bid.tenderId))?.title || `Tender #${bid.tenderId}`}</strong><small>Bid #{bid.id} · ₹{formatAmount(bid.amount)}</small></div>
                                                        <span className={`bid-status-badge bid-status-${String(bid.status || 'PENDING').toLowerCase()}`}>{bid.status || 'PENDING'}</span>
                                                    </li>
                                                ))}
                                            </ul>
                                        ) : <p className="dashboard-empty">You have not submitted any bids yet.</p>}
                                    </article>

                                    <article className="dashboard-list-card">
                                        <div className="dashboard-card-heading">
                                            <div><h3>Upcoming submission deadlines</h3><p>Open tenders you can still submit to.</p></div>
                                            <a href="#tenders">View all <ArrowRight size={15} /></a>
                                        </div>
                                        {upcomingBidderDeadlines.length ? (
                                            <ul className="dashboard-record-list">
                                                {upcomingBidderDeadlines.map((tender) => (
                                                    <li key={tender.id}>
                                                        <div><strong>{tender.title}</strong><small>#{tender.id} · {tender.department}</small></div>
                                                        <time dateTime={tender.deadline}>{formatDeadline(tender.deadline)}</time>
                                                    </li>
                                                ))}
                                            </ul>
                                        ) : <p className="dashboard-empty">No upcoming open-tender deadlines.</p>}
                                    </article>
                                </div>
                            </>
                        )}
                    </section>
                )}

                {/* Browse tenders */}
                {!selectedTender && !tenderDetailsNotFound && (
                <section className="tenders-section" id="tenders">
                    <div className="section-heading">
                        <div>
                            <div className="eyebrow">
                                {loggedInUser
                                    ? 'LIVE FROM PROCUREX API'
                                    : 'EXPLORE OPPORTUNITIES'}
                            </div>

                            <h2>
                                Find your next <span>opportunity.</span>
                            </h2>

                            <p>
                                {loggedInUser
                                    ? 'Tenders loaded from your Spring Boot backend.'
                                    : 'Explore sample tenders. Log in to load real records from the backend.'}
                            </p>
                        </div>

                        <span className="tender-count">
              {filteredTenders.length} opportunities
            </span>
                    </div>

                    {tenderStatusError && <p className="bid-error" role="alert">{tenderStatusError}</p>}
                    {tenderStatusMessage && <p className="bid-success" role="status">{tenderStatusMessage}</p>}

                    <div className="tender-toolbar">
                        <div className="search-box">
                            <Search size={19} />

                            <input
                                value={search}
                                onChange={(event) => {
                                    setSearch(event.target.value)
                                    setTenderPage(1)
                                }}
                                placeholder="Search tenders..."
                                aria-label="Search tenders"
                            />

                            {search && (
                                <button
                                    className="clear-search"
                                    onClick={() => {
                                        setSearch('')
                                        setTenderPage(1)
                                    }}
                                    aria-label="Clear search"
                                >
                                    <X size={17} />
                                </button>
                            )}
                        </div>

                        {!loggedInUser && (
                            <div className="filter-tabs">
                                {[
                                    'All Tenders',
                                    'Infrastructure',
                                    'Technology',
                                    'Construction',
                                ].map((tab) => (
                                    <button
                                        key={tab}
                                        className={
                                            activeTab === tab ? 'filter-tab active' : 'filter-tab'
                                        }
                                        onClick={() => {
                                            setActiveTab(tab)
                                            setTenderPage(1)
                                        }}
                                    >
                                        {tab}
                                    </button>
                                ))}
                            </div>
                        )}

                        <div className="tender-discovery-controls">
                            <label className="tender-sort-control">
                                <span>Sort by</span>
                                <select
                                    value={tenderSort}
                                    onChange={(event) => {
                                        setTenderSort(event.target.value)
                                        setTenderPage(1)
                                    }}
                                >
                                    <option value="newest">Newest first</option>
                                    <option value="deadline-asc">Deadline: earliest first</option>
                                    <option value="deadline-desc">Deadline: latest first</option>
                                    <option value="budget-asc">Budget: low to high</option>
                                    <option value="budget-desc">Budget: high to low</option>
                                </select>
                            </label>
                        </div>

                        {loggedInUser && (
                            <button
                                className="btn btn-outline"
                                onClick={() => setRefreshKey((value) => value + 1)}
                                disabled={tendersLoading}
                            >
                                <RefreshCw size={16} />
                                {tendersLoading ? 'Loading...' : 'Refresh'}
                            </button>
                        )}
                    </div>

                    <div className="filter-tabs tender-status-filters" role="group" aria-label="Filter tenders by status">
                        {tenderStatusFilters.map(({ label, value }) => (
                            <button
                                key={value}
                                type="button"
                                className={tenderStatusFilter === value ? 'filter-tab active' : 'filter-tab'}
                                aria-pressed={tenderStatusFilter === value}
                                onClick={() => {
                                    setTenderStatusFilter(value)
                                    setTenderPage(1)
                                }}
                            >
                                {label} <span className="filter-count">{tenderStatusCounts[value]}</span>
                            </button>
                        ))}
                    </div>

                    {tendersLoading && (
                        <p role="status">Loading tenders from the server...</p>
                    )}

                    {tendersError && (
                        <div role="alert" className="empty-state">
                            <p>{tendersError}</p>

                            <button
                                className="btn btn-outline"
                                onClick={() => setRefreshKey((value) => value + 1)}
                            >
                                Try again
                            </button>
                        </div>
                    )}

                    {!tendersLoading && !tendersError && (
                        <>
                            <div className="tender-grid">
                                {paginatedTenders.map((tender) => (
                                    <article className="tender-card" key={tender.id}>
                                        <div className="tender-card-top">
                      <span className="tender-category">
                        {tender.category || 'Tender'}
                      </span>

                                            <span className={`tender-status-badge tender-status-${getTenderStatus(tender).toLowerCase()}`}>
                                                {getTenderStatus(tender)}
                                            </span>
                                        </div>

                                        <small className="tender-id">
                                            {String(tender.id).startsWith('PX-')
                                                ? tender.id
                                                : `Tender #${tender.id}`}
                                        </small>

                                        <h3>{tender.title || 'Untitled tender'}</h3>

                                        <p className="department">
                                            <Building2 size={15} />
                                            {tender.department ||
                                                tender.description ||
                                                'Department not specified'}
                                        </p>

                                        <div className="tender-card-divider" />

                                        <div className="tender-meta">
                                            <div>
                                                <span>Estimated budget</span>
                                                <strong>
                                                    {(tender.estimatedBudget ?? tender.budget) != null ? (
                                                        <>
                                                            <IndianRupee size={15} />
                                                            {Number(tender.estimatedBudget ?? String(tender.budget).replace('₹', '').replaceAll(',', '')).toLocaleString('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}
                                                        </>
                                                    ) : (
                                                        'Not specified'
                                                    )}
                                                </strong>
                                            </div>

                                            <div>
                                                <span>Submission deadline</span>
                                                <strong>
                                                    <Clock size={15} />
                                                    {formatDeadline(tender.deadline)}
                                                </strong>
                                            </div>
                                        </div>

                                        <button
                                            className="tender-details"
                                            onClick={() => openTender(tender)}
                                        >
                                            View details <ChevronRight size={17} />
                                        </button>

                                        {isOfficer && Number.isInteger(Number(tender.id)) && (
                                            <div className="hero-actions" style={{ marginTop: '12px' }}>
                                                {getTenderStatus(tender) === 'OPEN' && (
                                                    <button className="btn btn-outline" type="button" onClick={() => handleCloseTender(tender)} disabled={tenderStatusLoadingId !== null}>
                                                        {tenderStatusLoadingId === tender.id ? 'Closing...' : 'Close tender'}
                                                    </button>
                                                )}
                                                <button
                                                    className="btn btn-primary"
                                                    type="button"
                                                    onClick={() => openManageBids(tender)}
                                                >
                                                    <Users size={16} /> Manage Bids
                                                </button>
                                                <button
                                                    className="btn btn-outline"
                                                    type="button"
                                                    onClick={() => startEditingTender(tender)}
                                                >
                                                    Edit
                                                </button>
                                                <button
                                                    className="btn btn-outline"
                                                    type="button"
                                                    onClick={() => handleDeleteTender(tender)}
                                                >
                                                    Delete
                                                </button>
                                            </div>
                                        )}
                                    </article>
                                ))}
                            </div>

                            {tenderPageCount > 1 && (
                                <nav className="tender-pagination" aria-label="Tender pages">
                                    <button
                                        className="btn btn-outline"
                                        type="button"
                                        onClick={() => setTenderPage((page) => Math.max(1, page - 1))}
                                        disabled={currentTenderPage <= 1}
                                    >
                                        Previous
                                    </button>
                                    <span aria-live="polite">Page {currentTenderPage} of {tenderPageCount}</span>
                                    <button
                                        className="btn btn-outline"
                                        type="button"
                                        onClick={() => setTenderPage((page) => Math.min(tenderPageCount, page + 1))}
                                        disabled={currentTenderPage >= tenderPageCount}
                                    >
                                        Next
                                    </button>
                                </nav>
                            )}

                            {filteredTenders.length === 0 && (
                                <div className="empty-state">
                                    <Search size={30} />
                                    <h3>No matching tenders</h3>
                                    <p>Try another keyword or clear your search.</p>

                                    <button
                                        className="btn btn-outline"
                                        onClick={() => {
                                            setSearch('')
                                            setActiveTab('All Tenders')
                                            setTenderStatusFilter('ALL')
                                            setTenderSort('newest')
                                            setTenderPage(1)
                                        }}
                                    >
                                        Clear filters
                                    </button>
                                </div>
                            )}
                        </>
                    )}

                    {!loggedInUser && (
                        <p className="demo-note">
                            <ShieldCheck size={15} />
                            Sample tenders are shown before login. Sign in to load backend
                            records.
                        </p>
                    )}
                </section>
                )}

                {(selectedTender || tenderDetailsNotFound) && (
                    <section className="tender-details-page" id="tender-details-page">
                        <div className="tender-details-page-header">
                            <button className="btn btn-outline" type="button" onClick={closeTender}>
                                <ArrowLeft size={16} /> Back to Browse Tenders
                            </button>
                            {selectedTender && !tenderDetailsLoading && (
                                <span className={`tender-status-badge tender-status-badge-large tender-status-${getTenderStatus(selectedTender).toLowerCase()}`}>
                                    {getTenderStatus(selectedTender)}
                                </span>
                            )}
                        </div>

                        {tenderDetailsLoading && (
                            <div className="empty-state" role="status">Loading tender details...</div>
                        )}

                        {tenderDetailsNotFound && (
                            <div className="empty-state" role="alert">
                                <FileText size={30} />
                                <h3>Tender not found</h3>
                                <p>Tender {tenderDetailsId ? `#${tenderDetailsId} ` : ''}could not be found. It may have been removed or is no longer available.</p>
                            </div>
                        )}

                        {tenderDetailsError && !tenderDetailsNotFound && (
                            <div className="bid-error" role="alert">
                                <p>{tenderDetailsError}</p>
                                {selectedTender && (
                                    <button className="btn btn-outline" type="button" onClick={() => openTender(selectedTender)}>
                                        Try again
                                    </button>
                                )}
                            </div>
                        )}

                        {selectedTender && !tenderDetailsLoading && (
                            <div className="tender-detail-layout">
                                <article className="tender-detail-card tender-detail-main">
                                    <div className="eyebrow">TENDER DETAILS · #{selectedTender.id}</div>
                                    <h1>{selectedTender.title}</h1>
                                    <p className="tender-detail-department">
                                        <Building2 size={17} /> {selectedTender.department}
                                    </p>

                                    <div className="tender-detail-divider" />
                                    <h2>Description</h2>
                                    <p className="tender-detail-description">
                                        {selectedTender.description || 'No description provided.'}
                                    </p>

                                    {selectedTender.eligibilityRequirements && (
                                        <div className="tender-requirements">
                                            <h2>Eligibility and requirements</h2>
                                            <p>{selectedTender.eligibilityRequirements}</p>
                                        </div>
                                    )}
                                </article>

                                <aside className="tender-detail-sidebar">
                                    <article className="tender-detail-card">
                                        <div className="tender-detail-summary-header">
                                            <h2>Submission overview</h2>
                                            <span className={`tender-status-badge tender-status-${getTenderStatus(selectedTender).toLowerCase()}`}>
                                                {getTenderStatus(selectedTender)}
                                            </span>
                                        </div>
                                        <dl className="tender-detail-facts">
                                            <div>
                                                <dt>Tender ID</dt>
                                                <dd>#{selectedTender.id}</dd>
                                            </div>
                                            <div>
                                                <dt>Estimated budget</dt>
                                                <dd>{selectedTender.estimatedBudget != null
                                                    ? `₹${formatAmount(selectedTender.estimatedBudget)}`
                                                    : 'Not specified'}</dd>
                                            </div>
                                            <div>
                                                <dt>Submission deadline</dt>
                                                <dd>{formatDeadline(selectedTender.deadline)}</dd>
                                            </div>
                                        </dl>
                                        <p className={`tender-deadline-indicator ${getTenderStatus(selectedTender) === 'OPEN' ? 'is-open' : 'is-expired'}`}>
                                            <Clock size={16} /> {tenderDeadlineMessage(selectedTender)}
                                        </p>
                                    </article>

                                    {isBidder && (
                                        <article className="tender-detail-card">
                                            <h2>Your bids for this tender</h2>
                                            {tenderBidInfoLoading && <p role="status">Loading your bid information...</p>}
                                            {tenderBidInfoError && <p className="bid-error" role="alert">{tenderBidInfoError}</p>}
                                            {!tenderBidInfoLoading && !tenderBidInfoError && myTenderBids.length === 0 && (
                                                <p className="tender-detail-muted">You have not submitted a bid for this tender yet.</p>
                                            )}
                                            {!tenderBidInfoLoading && !tenderBidInfoError && myTenderBids.map((bid) => (
                                                <div className="tender-own-bid" key={bid.id}>
                                                    <div className="tender-own-bid-heading">
                                                        <strong>Bid #{bid.id}</strong>
                                                        <span className={`bid-status-badge bid-status-${String(bid.status || 'PENDING').toLowerCase()}`}>
                                                            {bid.status || 'PENDING'}
                                                        </span>
                                                    </div>
                                                    <dl className="tender-detail-facts">
                                                        <div><dt>Company</dt><dd>{bid.bidderName}</dd></div>
                                                        <div><dt>Bid amount</dt><dd>₹{formatAmount(bid.amount)}</dd></div>
                                                    </dl>
                                                </div>
                                            ))}
                                        </article>
                                    )}

                                    {isOfficer && (
                                        <article className="tender-detail-card">
                                            <h2>Bid activity</h2>
                                            {tenderBidInfoLoading && <p role="status">Loading bid counts...</p>}
                                            {tenderBidInfoError && <p className="bid-error" role="alert">{tenderBidInfoError}</p>}
                                            {officerTenderBidStats && (
                                                <div className="tender-detail-bid-counts">
                                                    <div><span>Total</span><strong>{officerTenderBidStats.total}</strong></div>
                                                    <div><span>Pending</span><strong>{officerTenderBidStats.pending}</strong></div>
                                                    <div><span>Accepted</span><strong>{officerTenderBidStats.accepted}</strong></div>
                                                    <div><span>Rejected</span><strong>{officerTenderBidStats.rejected}</strong></div>
                                                </div>
                                            )}
                                            <div className="tender-detail-actions">
                                                <button className="btn btn-primary" type="button" onClick={() => openManageBids(selectedTender)}>
                                                    <Users size={16} /> Manage Bids
                                                </button>
                                                {getTenderStatus(selectedTender) === 'OPEN' && (
                                                    <button className="btn btn-outline" type="button" onClick={() => handleCloseTender(selectedTender)} disabled={tenderStatusLoadingId !== null}>
                                                        {tenderStatusLoadingId === selectedTender.id ? 'Closing...' : 'Close Tender'}
                                                    </button>
                                                )}
                                                {getTenderStatus(selectedTender) === 'CLOSED' && (
                                                    <button className="btn btn-outline" type="button" onClick={() => openManageBids(selectedTender)} disabled={tenderBidInfoLoading || !officerTenderBidStats || officerTenderBidStats.pending + officerTenderBidStats.accepted === 0}>
                                                        Award Tender
                                                    </button>
                                                )}
                                            </div>
                                            {getTenderStatus(selectedTender) === 'CLOSED' && officerTenderBidStats?.pending + officerTenderBidStats?.accepted === 0 && (
                                                <p className="tender-detail-muted">A tender needs a pending or accepted bid before it can be awarded.</p>
                                            )}
                                        </article>
                                    )}

                                    {isBidder && getTenderStatus(selectedTender) === 'OPEN' && (
                                        <form className="bid-form tender-detail-card tender-detail-bid-form" onSubmit={handleSubmitBid}>
                                            <h2>Submit Your Bid</h2>
                                            <p>Submit a proposal for this tender using your company details.</p>
                                            <div className="bid-form-group">
                                                <label htmlFor="companyName">Company name</label>
                                                <input id="companyName" type="text" value={companyName} onChange={(event) => setCompanyName(event.target.value)} placeholder="Enter your company name" maxLength={150} required />
                                            </div>
                                            <div className="bid-form-group">
                                                <label htmlFor="bidAmount">Bid amount (₹)</label>
                                                <input id="bidAmount" type="number" value={bidAmount} onChange={(event) => setBidAmount(event.target.value)} placeholder="Enter your bid amount" min="0.01" step="0.01" required />
                                            </div>
                                            {bidError && <p className="bid-error" role="alert">{bidError}</p>}
                                            {bidSuccess && <p className="bid-success" role="status">{bidSuccess}</p>}
                                            <button className="btn btn-primary" type="submit" disabled={bidSubmitting}>
                                                {bidSubmitting ? 'Submitting Bid...' : 'Submit Bid'}
                                                {!bidSubmitting && <ArrowRight size={17} />}
                                            </button>
                                        </form>
                                    )}

                                    {isBidder && getTenderStatus(selectedTender) !== 'OPEN' && (
                                        <p className="bid-error" role="status">Bidding is closed for this tender.</p>
                                    )}
                                </aside>
                            </div>
                        )}
                    </section>
                )}

                {/* My Bids */}
                {isBidder && !selectedTender && !tenderDetailsNotFound && (
                    <section className="tenders-section" id="my-bids">
                        <div className="section-heading">
                            <div>
                                <div className="eyebrow">YOUR PROCUREMENT ACTIVITY</div>
                                <h2>
                                    My <span>Bids.</span>
                                </h2>
                                <p>
                                    Track the bids you have submitted through ProcureX.
                                </p>
                            </div>

                            <span className="tender-count">
                {myBids.length} {myBids.length === 1 ? 'bid' : 'bids'}
              </span>
                        </div>

                        <div className="tender-toolbar">
                            <span>Your submitted bids</span>

                            <button
                                className="btn btn-outline"
                                onClick={() =>
                                    setBidsRefreshKey((value) => value + 1)
                                }
                                disabled={bidsLoading || bidActionLoadingId !== null}
                            >
                                <RefreshCw size={16} />
                                {bidsLoading ? 'Loading...' : 'Refresh bids'}
                            </button>
                        </div>

                        {bidActionError && <p className="bid-error" role="alert">{bidActionError}</p>}
                        {bidActionSuccess && <p className="bid-success" role="status">{bidActionSuccess}</p>}

                        {bidsLoading && (
                            <p role="status">Loading your bids...</p>
                        )}

                        {bidsError && (
                            <div className="empty-state" role="alert">
                                <p>{bidsError}</p>

                                <button
                                    className="btn btn-outline"
                                    onClick={() =>
                                        setBidsRefreshKey((value) => value + 1)
                                    }
                                >
                                    Try again
                                </button>
                            </div>
                        )}

                        {!bidsLoading && !bidsError && myBids.length === 0 && (
                            <div className="empty-state">
                                <FileText size={30} />
                                <h3>No bids submitted yet</h3>
                                <p>
                                    Browse the available tenders and submit your first bid.
                                </p>

                                <a className="btn btn-primary" href="#tenders">
                                    Browse Tenders <ArrowRight size={16} />
                                </a>
                            </div>
                        )}

                        {!bidsLoading && !bidsError && myBids.length > 0 && (
                            <div className="tender-grid">
                                {myBids.map((bid) => {
                                    const tender = liveTenders.find(
                                        (item) =>
                                            String(item.id) === String(bid.tenderId)
                                    )
                                    const status = String(bid.status || 'PENDING').toUpperCase()
                                    const canManage = canManageBid(bid, tender)
                                    const isEditing = String(editingBidId) === String(bid.id)
                                    const actionsBusy = bidActionLoadingId !== null

                                    return (
                                        <article className="tender-card" key={bid.id}>
                                            <div className="tender-card-top">
                        <span className="tender-category">
                          Submitted Bid
                        </span>

                                                <span className={`bid-status-badge bid-status-${status.toLowerCase()}`}>
                          {status}
                        </span>
                                            </div>

                                            <small className="tender-id">
                                                Bid #{bid.id}
                                            </small>

                                            <h3>
                                                {tender?.title || `Tender #${bid.tenderId}`}
                                            </h3>

                                            <p className="department">
                                                <Building2 size={15} />
                                                {tender?.department ||
                                                    'Department not specified'}
                                            </p>

                                            <div className="tender-card-divider" />

                                            <div className="tender-meta">
                                                <div>
                                                    <span>Your bid amount</span>
                                                    <strong>
                                                        <IndianRupee size={15} />
                                                        {formatAmount(bid.amount)}
                                                    </strong>
                                                </div>

                                                <div>
                                                    <span>Tender ID</span>
                                                    <strong>#{bid.tenderId}</strong>
                                                </div>
                                            </div>

                                            <p>
                                                <strong>Company:</strong> {bid.bidderName}
                                            </p>

                                            {canManage && !isEditing && (
                                                <div className="bid-actions">
                                                    <button className="btn btn-outline" type="button" onClick={() => handleStartEditBid(bid)} disabled={actionsBusy || editingBidId !== null}>Edit</button>
                                                    <button className="btn btn-outline bid-withdraw-button" type="button" onClick={() => handleWithdrawBid(bid)} disabled={actionsBusy || editingBidId !== null}>Withdraw</button>
                                                </div>
                                            )}

                                            {canManage && isEditing && (
                                                <form className="bid-form bid-edit-form" onSubmit={(event) => handleUpdateBid(event, bid)}>
                                                    <div className="bid-form-group">
                                                        <label htmlFor={`bid-company-${bid.id}`}>Company name</label>
                                                        <input id={`bid-company-${bid.id}`} value={bidEditForm.companyName} maxLength={150} required onChange={(event) => setBidEditForm((current) => ({ ...current, companyName: event.target.value }))} />
                                                    </div>
                                                    <div className="bid-form-group">
                                                        <label htmlFor={`bid-amount-${bid.id}`}>Bid amount</label>
                                                        <input id={`bid-amount-${bid.id}`} type="number" min="0.01" step="0.01" value={bidEditForm.amount} required onChange={(event) => setBidEditForm((current) => ({ ...current, amount: event.target.value }))} />
                                                    </div>
                                                    <div className="bid-edit-form-actions">
                                                        <button className="btn btn-primary" type="submit" disabled={actionsBusy}>{actionsBusy ? 'Saving...' : 'Save changes'}</button>
                                                        <button className="btn btn-outline" type="button" onClick={handleCancelEditBid} disabled={actionsBusy}>Cancel</button>
                                                    </div>
                                                </form>
                                            )}
                                        </article>
                                    )
                                })}
                            </div>
                        )}
                    </section>
                )}

                {/* How it works */}
                <section className="how-section" id="how-it-works">
                    <div className="section-heading centered">
                        <div className="eyebrow">A CLEARER WAY FORWARD</div>
                        <h2>
                            Procurement, <span>step by step.</span>
                        </h2>
                        <p>A simple workflow for both sides of the process.</p>
                    </div>

                    <div className="steps-grid">
                        <article className="step-card">
                            <span className="step-number">01</span>
                            <span className="step-icon">
                <Users size={24} />
              </span>
                            <h3>Create an account</h3>
                            <p>
                                Register securely as a bidder to discover opportunities and
                                submit bids.
                            </p>
                        </article>

                        <article className="step-card">
                            <span className="step-number">02</span>
                            <span className="step-icon">
                <FileText size={24} />
              </span>
                            <h3>Publish or explore</h3>
                            <p>
                                Officers publish tenders while bidders browse relevant
                                opportunities.
                            </p>
                        </article>

                        <article className="step-card">
                            <span className="step-number">03</span>
                            <span className="step-icon">
                <Gavel size={24} />
              </span>
                            <h3>Submit a bid</h3>
                            <p>
                                Eligible bidders submit proposals before the tender deadline.
                            </p>
                        </article>
                    </div>
                </section>

                {/* Login call to action */}
                <section className="auth-section" id="auth">
                    <div>
                        <div className="eyebrow">
                            {loggedInUser
                                ? 'WELCOME TO PROCUREX'
                                : 'READY TO GET STARTED?'}
                        </div>

                        <h2>
                            {loggedInUser ? (
                                'You are signed in.'
                            ) : (
                                <>
                                    Your next opportunity starts <span>here.</span>
                                </>
                            )}
                        </h2>

                        <p>
                            {loggedInUser
                                ? `Signed in as ${loggedInUser.email} (${loggedInUser.role}).`
                                : 'Create your account to explore the ProcureX platform.'}
                        </p>
                    </div>

                    <div className="auth-actions">
                        {loggedInUser ? (
                            <button
                                className="btn btn-outline btn-large"
                                onClick={handleLogout}
                            >
                                Log out
                            </button>
                        ) : (
                            <>
                                <button
                                    className="btn btn-primary btn-large"
                                    onClick={() => openAuth('register')}
                                >
                                    Create bidder account <ArrowRight size={17} />
                                </button>

                                <button
                                    className="btn btn-outline btn-large"
                                    onClick={() => openAuth('login')}
                                >
                                    Log in to ProcureX
                                </button>
                            </>
                        )}
                    </div>
                </section>
            </main>

            <footer className="footer">
                <a className="brand footer-brand" href="#home">
          <span className="brand-icon">
            <Gavel size={20} />
          </span>
                    <span>
            Procure<span className="brand-accent">X</span>
          </span>
                </a>

                <p>Making procurement simpler, clearer, and more accessible.</p>

                <span>© 2026 ProcureX · Placement Project Demo</span>
            </footer>
        </div>
    )
}

export default App
