import { useState } from 'react'
import api, { getErrorMessage } from '../api/client'

// Example questions: show the admin what the assistant CAN answer (and nudge away from what it can't)
const EXAMPLES = [
  'Which department had the most no-shows in the last 30 days?',
  'What are the busiest booking hours this week?',
  'What is the average wait in each department over the last 90 days?',
]

export default function AskAnalyticsPanel() {
  const [question, setQuestion] = useState('')
  const [answer, setAnswer] = useState(null)        // { answer, disclaimer }
  const [asking, setAsking] = useState(false)
  const [error, setError] = useState('')

  async function ask(e) {
    e.preventDefault()
    const q = question.trim()
    if (!q) return
    setAsking(true)
    setError('')
    setAnswer(null)
    try {
      // 35 s: the server allows the AI 30 s; the default 15 s client timeout would give up too early
      const { data } = await api.post('/api/admin/agent/chat', { question: q }, { timeout: 35000 })
      setAnswer(data)
    } catch (err) {
      setError(getErrorMessage(err))
    } finally {
      setAsking(false)
    }
  }

  return (
    <section className="mt-6 rounded-xl border border-line bg-white p-5">
      <h3 className="font-semibold">Ask analytics</h3>
      <p className="mt-1 text-sm text-muted">
        Ask about department load, peak hours, no-shows or wait times. Read-only: it cannot change anything.
      </p>

      <form onSubmit={ask} className="mt-4">
        <label htmlFor="agent-question" className="sr-only">Your question</label>
        <textarea id="agent-question" rows={2} maxLength={1000} value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="e.g. Which department is busiest today?"
          className="w-full rounded-md border border-line bg-white px-3 py-2.5" />

        <div className="mt-2 flex flex-wrap gap-2">
          {EXAMPLES.map((ex) => (
            <button key={ex} type="button" onClick={() => setQuestion(ex)}
              className="rounded-full border border-line bg-white px-3 py-1 text-xs hover:bg-paper">
              {ex}
            </button>
          ))}
        </div>

        <button type="submit" disabled={asking || !question.trim()}
          className="mt-3 rounded-md bg-ward-700 px-4 py-2 font-semibold text-white hover:bg-ward-800 disabled:opacity-60">
          {asking ? 'Thinking…' : 'Ask'}
        </button>
      </form>

      {error && <p role="alert" className="mt-4 border-l-4 border-alert bg-red-50 px-3 py-2 text-sm text-alert">{error}</p>}

      {answer && (
        <div className="mt-4 rounded-md bg-paper px-4 py-3" aria-live="polite">
          {/* Plain text, never HTML: React escapes it, so AI output can't inject markup */}
          <p className="whitespace-pre-line text-sm">{answer.answer}</p>
          <p className="mt-2 text-xs text-muted">{answer.disclaimer}</p>
        </div>
      )}
    </section>
  )
}