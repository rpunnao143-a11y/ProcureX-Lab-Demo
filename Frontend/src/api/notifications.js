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
            data.message || data.error || `Request failed (${response.status})`
        )
    }

    return data
}

// Get all notifications
export async function getNotifications() {
    const response = await fetch(`${API_BASE_URL}/notifications`, {
        method: 'GET',
        headers: getAuthHeaders(),
    })

    return readResponse(response)
}

// Get unread notification count
export async function getUnreadCount() {
    const response = await fetch(
        `${API_BASE_URL}/notifications/unread-count`,
        {
            method: 'GET',
            headers: getAuthHeaders(),
        }
    )

    return readResponse(response)
}

// Mark one notification as read
export async function markNotificationAsRead(notificationId) {
    const response = await fetch(
        `${API_BASE_URL}/notifications/${notificationId}/read`,
        {
            method: 'PUT',
            headers: getAuthHeaders(),
        }
    )

    return readResponse(response)
}

// Mark all notifications as read
export async function markAllNotificationsAsRead() {
    const response = await fetch(
        `${API_BASE_URL}/notifications/read-all`,
        {
            method: 'PUT',
            headers: getAuthHeaders(),
        }
    )

    return readResponse(response)
}
