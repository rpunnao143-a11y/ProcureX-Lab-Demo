
import { API_BASE_URL } from './config'

async function request(endpoint, options = {}) {
    const response = await fetch(`${API_BASE_URL}${endpoint}`, {
        ...options,
        headers: {
            'Content-Type': 'application/json',
            ...options.headers,
        },
    })

    const text = await response.text()
    let data = {}

    if (text) {
        try {
            data = JSON.parse(text)
        } catch {
            data = { message: text }
        }
    }

    if (!response.ok) {
        throw new Error(
            data.message || data.error || `Request failed: ${response.status}`
        )
    }

    return data
}

export function registerUser({ name, email, password }) {
    return request('/auth/register', {
        method: 'POST',
        body: JSON.stringify({ name, email, password }),
    })
}

export function loginUser({ email, password }) {
    return request('/auth/login', {
        method: 'POST',
        body: JSON.stringify({ email, password }),
    })
}
