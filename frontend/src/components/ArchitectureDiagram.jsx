// ArchitectureDiagram.jsx — "How it works": a drawing of the ShadowBase data flow, made
// with inline SVG (no images, no libraries).
//
//   Production DB → Debezium → Kafka topic → Replayer → Shadow DB
//                                                          ⇅
//                                  React UI  ⇄  Spring Boot API
//
// The SVG uses a "viewBox", so it scales to the width of its container. On phones a second,
// taller layout (boxes stacked top to bottom) is used, picked with window.matchMedia.
// Colours come from CSS variables (see .arch-diagram in index.css), so it fits the dark theme.
import { useEffect, useState } from 'react'

const PHONE_QUERY = '(max-width: 640px)' // narrower than this → the stacked layout

// The boxes: an id, a title and a short second line.
const BOXES = [
  { id: 'prod', title: 'Production DB', sub: 'MySQL binlog' },
  { id: 'debezium', title: 'Debezium', sub: 'Kafka Connect :8083' },
  { id: 'kafka', title: 'Kafka topic', sub: 'change events' },
  { id: 'replayer', title: 'Replayer', sub: 'replays the changes' },
  { id: 'shadow', title: 'Shadow DB', sub: 'Testcontainers' },
  { id: 'api', title: 'Spring Boot API', sub: ':8080' },
  { id: 'ui', title: 'React UI', sub: 'this app' },
]

// The arrows: from → to. "both" = arrowheads at both ends (two-way), "dashed" = control link.
const ARROWS = [
  { from: 'prod', to: 'debezium' },
  { from: 'debezium', to: 'kafka' },
  { from: 'kafka', to: 'replayer' },
  { from: 'replayer', to: 'shadow' },
  { from: 'api', to: 'shadow', both: true, dashed: true },
  { from: 'ui', to: 'api', both: true },
]

// Where each box goes in the two layouts (x, y = top-left corner).
const LAYOUTS = {
  wide: {
    viewBox: '0 0 1000 260',
    width: 150,
    height: 64,
    positions: {
      prod: [10, 30],
      debezium: [217, 30],
      kafka: [425, 30],
      replayer: [632, 30],
      shadow: [840, 30],
      api: [840, 180],
      ui: [632, 180],
    },
  },
  phone: {
    viewBox: '0 0 300 790',
    width: 220,
    height: 64,
    positions: {
      prod: [40, 10],
      debezium: [40, 120],
      kafka: [40, 230],
      replayer: [40, 340],
      shadow: [40, 450],
      api: [40, 590],
      ui: [40, 710],
    },
  },
}

// Works out where an arrow between two boxes starts and ends:
// boxes on the same row are joined side to side, others top to bottom.
function arrowPoints(layout, fromId, toId) {
  const [x1, y1] = layout.positions[fromId]
  const [x2, y2] = layout.positions[toId]
  const w = layout.width
  const h = layout.height
  const gap = 4 // leave a little space so the arrowhead doesn't touch the box
  if (y1 === y2) {
    // Same row: from the side of one box to the side of the other.
    const leftToRight = x1 < x2
    return {
      x1: leftToRight ? x1 + w + gap : x1 - gap,
      y1: y1 + h / 2,
      x2: leftToRight ? x2 - gap : x2 + w + gap,
      y2: y2 + h / 2,
    }
  }
  // Different rows: from the top/bottom of one box to the bottom/top of the other.
  const downwards = y1 < y2
  return {
    x1: x1 + w / 2,
    y1: downwards ? y1 + h + gap : y1 - gap,
    x2: x2 + w / 2,
    y2: downwards ? y2 - gap : y2 + h + gap,
  }
}

// true on phone-width screens. Updates when the window is resized.
function usePhoneLayout() {
  const [isPhone, setIsPhone] = useState(
    () => typeof window !== 'undefined' && window.matchMedia(PHONE_QUERY).matches,
  )
  useEffect(() => {
    const media = window.matchMedia(PHONE_QUERY)
    const handleChange = (event) => setIsPhone(event.matches)
    media.addEventListener('change', handleChange)
    return () => media.removeEventListener('change', handleChange) // clean up
  }, [])
  return isPhone
}

function ArchitectureDiagram() {
  const layout = usePhoneLayout() ? LAYOUTS.phone : LAYOUTS.wide

  return (
    <svg
      className="arch-diagram"
      viewBox={layout.viewBox}
      role="img"
      aria-label="ShadowBase architecture: changes in the production MySQL database are read from its binlog by Debezium (Kafka Connect on port 8083), sent to a Kafka topic, and replayed by the Replayer into a Shadow DB started with Testcontainers. The React UI talks to the Spring Boot API on port 8080, which works with the Shadow DB."
    >
      {/* Arrowhead shapes, used by the lines below via marker-start / marker-end */}
      <defs>
        <marker id="arch-arrow-end" viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto">
          <path className="arch-arrowhead" d="M 0 0 L 10 5 L 0 10 z" />
        </marker>
        <marker id="arch-arrow-start" viewBox="0 0 10 10" refX="1" refY="5" markerWidth="7" markerHeight="7" orient="auto">
          <path className="arch-arrowhead" d="M 10 0 L 0 5 L 10 10 z" />
        </marker>
      </defs>

      {/* The arrows (drawn first, so the boxes sit on top) */}
      {ARROWS.map((arrow) => {
        const p = arrowPoints(layout, arrow.from, arrow.to)
        return (
          <line
            key={`${arrow.from}-${arrow.to}`}
            className={arrow.dashed ? 'arch-line dashed' : 'arch-line'}
            x1={p.x1}
            y1={p.y1}
            x2={p.x2}
            y2={p.y2}
            markerEnd="url(#arch-arrow-end)"
            markerStart={arrow.both ? 'url(#arch-arrow-start)' : undefined}
          />
        )
      })}

      {/* The boxes: rounded rectangle, title and a short second line */}
      {BOXES.map((box) => {
        const [x, y] = layout.positions[box.id]
        const centerX = x + layout.width / 2
        // The shadow DB is the "star" of the app, so it gets the accent border.
        const boxClass = box.id === 'shadow' ? 'arch-box highlight' : 'arch-box'
        return (
          <g key={box.id}>
            <rect className={boxClass} x={x} y={y} width={layout.width} height={layout.height} rx="10" />
            <text className="arch-title" x={centerX} y={y + 27} textAnchor="middle">
              {box.title}
            </text>
            <text className="arch-sub" x={centerX} y={y + 47} textAnchor="middle">
              {box.sub}
            </text>
          </g>
        )
      })}
    </svg>
  )
}

export default ArchitectureDiagram
