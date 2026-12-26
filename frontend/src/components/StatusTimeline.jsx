import React from 'react';

const STEPS = ['PLACED', 'ACCEPTED', 'READY', 'PICKED_UP', 'DELIVERED'];

export default function StatusTimeline({ status }) {
  if (status === 'CANCELLED') {
    return (
      <div className="alert alert-error" style={{ marginTop: 12 }}>
        <strong>Order Status: CANCELLED</strong>
        <span>This order was cancelled before pickup.</span>
      </div>
    );
  }

  const currentIndex = STEPS.indexOf(status);

  return (
    <div className="timeline-steps">
      {STEPS.map((step, idx) => {
        let cls = 'timeline-step';
        if (idx < currentIndex) cls += ' done';
        else if (idx === currentIndex) cls += ' active';
        return (
          <div key={step} className={cls}>
            {step.replace('_', ' ')}
          </div>
        );
      })}
    </div>
  );
}
