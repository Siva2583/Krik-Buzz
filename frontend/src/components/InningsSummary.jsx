export default function InningsSummary({ summary }) {
  if (!summary?.highlights?.length) return null;
  return <section className="innings-summary" aria-label={`Innings ${summary.innings} highlights`}>
    <div className="summary-heading"><span className="summary-icon">✦</span><div><small>INNINGS {summary.innings} · CYCLE {summary.cycle}</small><h3>Three moments to remember</h3></div><b>{summary.runs}/{summary.wickets}</b></div>
    <ol>{summary.highlights.map((highlight, index) => <li key={`${summary.id}-${index}`}><span>{String(index + 1).padStart(2, '0')}</span>{highlight}</li>)}</ol>
  </section>;
}
