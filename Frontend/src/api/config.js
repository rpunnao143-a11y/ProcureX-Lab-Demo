const configuredApiBaseUrl = import.meta.env.VITE_API_BASE_URL?.trim()

if (import.meta.env.PROD && !configuredApiBaseUrl) {
    throw new Error(
        'VITE_API_BASE_URL must be set when building ProcureX for production.'
    )
}

const apiBaseUrl = configuredApiBaseUrl || 'http://localhost:8080/api'

let parsedApiBaseUrl
try {
    parsedApiBaseUrl = new URL(apiBaseUrl)
} catch {
    throw new Error('VITE_API_BASE_URL must be an absolute HTTP(S) URL.')
}

if (!['http:', 'https:'].includes(parsedApiBaseUrl.protocol) ||
    parsedApiBaseUrl.username ||
    parsedApiBaseUrl.password ||
    parsedApiBaseUrl.search ||
    parsedApiBaseUrl.hash) {
    throw new Error(
        'VITE_API_BASE_URL must be an HTTP(S) API URL without credentials, query, or fragment.'
    )
}

export const API_BASE_URL = apiBaseUrl.replace(/\/+$/, '')

export function getSessionToken() {
    const token = sessionStorage.getItem('procurexToken')
    if (!token) {
        expireSession()
    }
    return token
}

export function handleUnauthorizedResponse(response) {
    if (response.status === 401) {
        expireSession()
    }
}

function expireSession() {
    sessionStorage.removeItem('procurexToken')
    sessionStorage.removeItem('procurexUser')
    window.dispatchEvent(new Event('procurex:session-expired'))
}
