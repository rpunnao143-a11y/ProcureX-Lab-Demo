import { API_BASE_URL, getSessionToken, handleUnauthorizedResponse } from './config'

export async function getOfficerDashboard() {
    const token = getSessionToken()
    if (!token) {
        throw new Error('Please log in to continue.')
    }

    const response = await fetch(`${API_BASE_URL}/dashboard/officer`, {
        method: 'GET',
        headers: { Authorization: `Bearer ${token}` },
    })
    handleUnauthorizedResponse(response)

    const text = await response.text()
    let data = null
    if (text) {
        try {
            data = JSON.parse(text)
        } catch {
            throw new Error('The server returned an invalid dashboard response.')
        }
    }

    if (!response.ok) {
        throw new Error(
            data?.message || data?.error || `Request failed (${response.status}).`
        )
    }

    return data
}
