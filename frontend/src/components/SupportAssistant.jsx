import React, { useState } from 'react';
import { Bot, Send } from 'lucide-react';
import { supportApi, extractErrorMessage } from '../services/api';

const QUICK_PROMPTS = [
  'Where is my order?',
  'Why is my order late?',
  'What is the current order status?',
  'How long will delivery take?'
];

export default function SupportAssistant({ orderId }) {
  const [question, setQuestion] = useState('Where is my order?');
  const [response, setResponse] = useState(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleAsk = async (qOverride) => {
    const q = (qOverride || question).trim();
    if (!q || !orderId) return;
    setLoading(true);
    setError('');
    try {
      const data = await supportApi.ask(orderId, q);
      setResponse(data);
    } catch (err) {
      setError(extractErrorMessage(err));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="card">
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 12 }}>
        <Bot size={18} color="#e54331" />
        <h3 style={{ margin: 0, fontSize: 16 }}>Tomato Live AI Support</h3>
      </div>
      <p style={{ margin: '0 0 12px', fontSize: 13, color: '#6d625f' }}>
        Answers are generated exclusively from live MySQL order records, Redis rider telemetry, and delay analytics.
      </p>

      <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginBottom: 12 }}>
        {QUICK_PROMPTS.map((p) => (
          <button
            key={p}
            type="button"
            className="btn btn-secondary btn-sm"
            onClick={() => {
              setQuestion(p);
              handleAsk(p);
            }}
          >
            {p}
          </button>
        ))}
      </div>

      <div style={{ display: 'flex', gap: 8 }}>
        <input
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="Ask about order status, rider location, ETA, or delays..."
        />
        <button className="btn" type="button" disabled={loading || !orderId} onClick={() => handleAsk()}>
          <Send size={14} /> {loading ? 'Checking...' : 'Ask'}
        </button>
      </div>

      {error && <div className="alert alert-error" style={{ marginTop: 12 }}>{error}</div>}

      {response && (
        <div style={{ marginTop: 14, padding: 14, borderRadius: 12, background: '#faf4ef', border: '1px solid #ede3de' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 8, flexWrap: 'wrap', gap: 6 }}>
            <span className={`badge ${response.delayed ? 'badge-warn' : 'badge-ok'}`}>
              Delay Category: {response.delayCategory}
            </span>
            <span className="mono" style={{ color: '#6d625f' }}>
              Tools: {(response.toolsInvoked || []).join(', ')}
            </span>
          </div>
          <p style={{ margin: 0, lineHeight: 1.55, fontSize: 14 }}>{response.answer}</p>
        </div>
      )}
    </div>
  );
}
