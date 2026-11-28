
import { API_BASE_URL, getSessionToken, handleUnauthorizedResponse } from './config'

function getAuthHeaders() {
    const token = getSessionToken()

    if (!token) {
        throw new Error('Please log in to continue.')
    }

    return {
        Authorization: `Bearer ${token}`,
    }
}

async function readResponse(response) {
    handleUnauthorizedResponse(response)
    const text = await response.text()
    let data = null

    if (text) {
        try {
            data = JSON.parse(text)
        } catch {
            throw new Error('The server returned an invalid response.')
        }
    }

    if (!response.ok) {
        throw new Error(
            data?.message ||
            data?.error ||
            `Request failed with status ${response.status}`
        )
    }

    return data
}

// Get all tenders
export async function getTenders() {
    const response = await fetch(`${API_BASE_URL}/tenders`, {
        method: 'GET',
        headers: getAuthHeaders(),
    })

    const data = await readResponse(response)

    if (!Array.isArray(data)) {
        throw new Error('Unexpected tender response format.')
    }

    return data
}

// Create a new tender (OFFICER only)
export async function createTender(tender) {
    const response = await fetch(`${API_BASE_URL}/tenders`, {
        method: 'POST',
        headers: {
            ...getAuthHeaders(),
            'Content-Type': 'application/json',
        },
        body: JSON.stringify(tender),
    })

    return readResponse(response)
}

// Get a tender by ID
export async function getTenderById(id) {
    const response = await fetch(
        `${API_BASE_URL}/tenders/${encodeURIComponent(id)}`,
        {
            method: 'GET',
            headers: getAuthHeaders(),
        }
    )

    return readResponse(response)
}

// Update a tender (OFFICER only)
export async function updateTender(id, tender) {
    const response = await fetch(
        `${API_BASE_URL}/tenders/${encodeURIComponent(id)}`,
        {
            method: 'PUT',
            headers: {
                ...getAuthHeaders(),
                'Content-Type': 'application/json',
            },
            body: JSON.stringify(tender),
        }
    )

    return readResponse(response)
}

// Delete a tender (OFFICER only)
export async function deleteTender(id) {
    const response = await fetch(
        `${API_BASE_URL}/tenders/${encodeURIComponent(id)}`,
        {
            method: 'DELETE',
            headers: getAuthHeaders(),
        }
    )

    if (!response.ok) {
        await readResponse(response)
    }
}

// Close an open tender (OFFICER only).
export async function closeTender(id) {
    const response = await fetch(
        `${API_BASE_URL}/tenders/${encodeURIComponent(id)}/close`,
        {
            method: 'POST',
            headers: getAuthHeaders(),
        }
    )

    return readResponse(response)
}

// Award a closed tender to one of its bids (OFFICER only).
export async function awardTender(id, winningBidId) {
    const response = await fetch(
        `${API_BASE_URL}/tenders/${encodeURIComponent(id)}/award`,
        {
            method: 'POST',
            headers: {
                ...getAuthHeaders(),
                'Content-Type': 'application/json',
            },
            body: JSON.stringify({ winningBidId }),
        }
    )

    return readResponse(response)
}
