export default function InningsSummary({ summary }) {
  if (!summary?.highlights?.length) return null;
  return <section className="innings-summary" aria-label={`Innings ${summary.innings} highlights`}>
    <div className="summary-heading"><div><p>Innings {summary.innings}</p><h3>Highlights</h3></div><strong>{summary.runs}/{summary.wickets}</strong></div>
    <ol>{summary.highlights.map((highlight, index) => <li key={`${summary.id}-${index}`}>{highlight}</li>)}</ol>
  </section>;
}
