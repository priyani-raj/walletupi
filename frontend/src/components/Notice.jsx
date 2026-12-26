export default function Notice({ notice, onClose }) {
  if (!notice) return null;
  return (
    <div className={`notice ${notice.kind}`} role={notice.kind === 'error' ? 'alert' : 'status'}>
      <span>{notice.text}</span>
      <button className="close" onClick={onClose} aria-label="Dismiss">
        ×
      </button>
    </div>
  );
}
