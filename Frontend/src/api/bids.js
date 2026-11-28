
import { API_BASE_URL, getSessionToken, handleUnauthorizedResponse } from './config'

async function apiRequest(url, options = {}) {
    const token = getSessionToken()

    if (!token) {
        throw new Error('Please log in first.')
    }

    const response = await fetch(url, {
        ...options,
        headers: {
            ...(options.body
                ? { 'Content-Type': 'application/json' }
                : {}),
            Authorization: `Bearer ${token}`,
            ...options.headers,
        },
    })
    handleUnauthorizedResponse(response)

    const text = await response.text()
    let data = {}

    if (text) {
        try {
            data = JSON.parse(text)
        } catch {
            throw new Error('The server returned an invalid response.')
        }
    }

    if (!response.ok) {
        throw new Error(
            data.message ||
            data.error ||
            `Request failed (${response.status}).`
        )
    }

    return data
}

// Submit a new bid
export async function submitBid({ tenderId, companyName, amount }) {
    return apiRequest(`${API_BASE_URL}/bids`, {
        method: 'POST',
        body: JSON.stringify({
            tenderId,
            companyName,
            amount: Number(amount),
        }),
    })
}

// Update a pending bid owned by the authenticated bidder.
export async function updateBid({ bidId, tenderId, companyName, amount }) {
    return apiRequest(`${API_BASE_URL}/bids/${encodeURIComponent(bidId)}`, {
        method: 'PUT',
        body: JSON.stringify({
            tenderId,
            companyName: companyName.trim(),
            amount: Number(amount),
        }),
    })
}

// Withdraw a pending bid owned by the authenticated bidder.
export async function withdrawBid(bidId) {
    return apiRequest(`${API_BASE_URL}/bids/${encodeURIComponent(bidId)}`, {
        method: 'DELETE',
    })
}

// Get bids belonging to the logged-in bidder
export async function getMyBids() {
    const data = await apiRequest(`${API_BASE_URL}/bids/my`)

    if (!Array.isArray(data)) {
        throw new Error('Unexpected response while loading your bids.')
    }

    return data
}

// Get all bids for a particular tender
export async function getBidsForTender(tenderId) {
    const data = await apiRequest(
        `${API_BASE_URL}/bids/tender/${tenderId}`
    )

    if (!Array.isArray(data)) {
        throw new Error('Unexpected response while loading tender bids.')
    }

    return [...data].sort(
        (a, b) => Number(a.amount) - Number(b.amount)
    )
}

// Accept or reject a bid (Officer only)
export async function decideBid(bidId, status) {
    if (!['ACCEPTED', 'REJECTED'].includes(status)) {
        throw new Error('Invalid bid decision.')
    }

    return apiRequest(`${API_BASE_URL}/bids/${bidId}/decision`, {
        method: 'PUT',
        body: JSON.stringify({ status }),
    })
}
