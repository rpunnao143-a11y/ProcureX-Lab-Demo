
import { useState } from 'react'
import { registerUser, loginUser } from './api/auth'
import { ArrowLeft, Eye, EyeOff, LoaderCircle, ShieldCheck } from 'lucide-react'
import './AuthForm.css'

export default function AuthForm({ initialMode = 'login', sessionExpired = false, onSuccess, onClose }) {
    const [mode, setMode] = useState(initialMode)
    const [name, setName] = useState('')
    const [email, setEmail] = useState('')
    const [password, setPassword] = useState('')
    const [showPassword, setShowPassword] = useState(false)
    const [loading, setLoading] = useState(false)
    const [error, setError] = useState('')
    const [message, setMessage] = useState('')

    async function handleSubmit(event) {
        event.preventDefault()
        setError('')
        setMessage('')
        setLoading(true)

        try {
            if (mode === 'register') {
                await registerUser({ name: name.trim(), email: email.trim(), password })
                setMessage('Account created successfully! Please log in.')
                setMode('login')
                setPassword('')
            } else {
                const data = await loginUser({ email: email.trim(), password })

                // Keep the token for authenticated API requests.
                sessionStorage.setItem('procurexToken', data.accessToken)
                sessionStorage.setItem(
                    'procurexUser',
                    JSON.stringify({
                        userId: data.userId,
                        email: data.email,
                        role: data.role,
                    })
                )

                onSuccess?.(data)
            }
        } catch (err) {
            setError(err.message || 'Something went wrong. Please try again.')
        } finally {
            setLoading(false)
        }
    }

    return (
        <section className="auth-form-section" aria-labelledby="auth-form-title">
            <div className="auth-form-card">
                <button className="auth-back-button" type="button" onClick={onClose}>
                    <ArrowLeft size={17} /> Back to ProcureX
                </button>

                <div className="auth-form-brand">
                    <span className="auth-form-brand-icon"><ShieldCheck size={25} /></span>
                    <span>Procure<span>X</span></span>
                </div>

                <p className="auth-form-eyebrow">
                    {mode === 'register' ? 'JOIN PROCUREX' : 'WELCOME BACK'}
                </p>
                <h2 id="auth-form-title">
                    {mode === 'register' ? 'Create your account' : 'Log in to ProcureX'}
                </h2>
                <p className="auth-form-subtitle">
                    {mode === 'register'
                        ? 'Register as a bidder to explore procurement opportunities.'
                        : 'Enter your details to continue to your workspace.'}
                </p>

                {error && <div className="auth-message auth-error" role="alert">{error}</div>}
                {sessionExpired && <div className="auth-message auth-error" role="status">Your session expired. Please log in again.</div>}
                {message && <div className="auth-message auth-success" role="status">{message}</div>}

                <form onSubmit={handleSubmit}>
                    {mode === 'register' && (
                        <label className="auth-field">
                            Full name
                            <input
                                type="text"
                                autoComplete="name"
                                value={name}
                                onChange={(event) => setName(event.target.value)}
                                placeholder="Enter your full name"
                                required
                            />
                        </label>
                    )}

                    <label className="auth-field">
                        Email address
                        <input
                            type="email"
                            autoComplete="email"
                            value={email}
                            onChange={(event) => setEmail(event.target.value)}
                            placeholder="you@example.com"
                            required
                        />
                    </label>

                    <label className="auth-field">
                        Password
                        <span className="auth-password-wrap">
              <input
                  type={showPassword ? 'text' : 'password'}
                  autoComplete={mode === 'register' ? 'new-password' : 'current-password'}
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  placeholder={mode === 'register' ? 'At least 8 characters' : 'Enter your password'}
                  minLength={mode === 'register' ? 8 : undefined}
                  required
              />
              <button
                  type="button"
                  className="auth-eye-button"
                  onClick={() => setShowPassword(!showPassword)}
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
              >
                {showPassword ? <EyeOff size={18} /> : <Eye size={18} />}
              </button>
            </span>
                    </label>

                    <button className="btn btn-primary auth-submit" type="submit" disabled={loading}>
                        {loading ? (
                            <><LoaderCircle className="auth-spinner" size={18} /> Please wait...</>
                        ) : mode === 'register' ? (
                            'Create bidder account'
                        ) : (
                            'Log in'
                        )}
                    </button>
                </form>

                <p className="auth-switch">
                    {mode === 'register' ? 'Already have an account?' : 'New to ProcureX?'}
                    {' '}
                    <button
                        type="button"
                        onClick={() => {
                            setMode(mode === 'register' ? 'login' : 'register')
                            setError('')
                            setMessage('')
                        }}
                    >
                        {mode === 'register' ? 'Log in' : 'Create an account'}
                    </button>
                </p>

                <p className="auth-security-note">
                    <ShieldCheck size={15} /> Protected by ProcureX role-based access
                </p>
            </div>
        </section>
    )
}
