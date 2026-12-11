import { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import { MaterialIcon } from '@/components/ui/MaterialIcon';

import { navItems } from './navigation';

interface Action {
  id: string;
  label: string;
  section: string;
  icon: string;
  onSelect: () => void;
}

interface CommandPaletteProps {
  open: boolean;
  onClose: () => void;
}

export default function CommandPalette({ open, onClose }: CommandPaletteProps) {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [selectedIndex, setSelectedIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);
  const listRef = useRef<HTMLDivElement>(null);

  const nav = (path: string) => () => { navigate(path); onClose(); };

  const actions: Action[] = navItems.map(({ path, label, icon, group }) => ({
    id: path, label, icon, section: group, onSelect: nav(path),
  }));

  const filtered = query.trim()
    ? actions.filter((a) =>
        a.label.toLowerCase().includes(query.toLowerCase()) ||
        a.section.toLowerCase().includes(query.toLowerCase())
      )
    : actions;

  const grouped = filtered.reduce<Record<string, Action[]>>((acc, a) => {
    (acc[a.section] ??= []).push(a);
    return acc;
  }, {});

  useEffect(() => {
    if (open) {
      setQuery('');
      setSelectedIndex(0);
      const trigger = document.activeElement;
      const frame = requestAnimationFrame(() => inputRef.current?.focus());
      return () => {
        cancelAnimationFrame(frame);
        if (trigger instanceof HTMLElement && trigger.isConnected) trigger.focus();
      };
    }
  }, [open]);

  useEffect(() => { setSelectedIndex(0); }, [query]);

  useEffect(() => {
    const el = listRef.current?.querySelector('[data-selected="true"]');
    el?.scrollIntoView({ block: 'nearest' });
  }, [selectedIndex]);

  const handleKeyDown = useCallback(
    (e: React.KeyboardEvent) => {
      switch (e.key) {
        case 'ArrowDown':
          e.preventDefault();
          setSelectedIndex((i) => Math.min(i + 1, filtered.length - 1));
          break;
        case 'ArrowUp':
          e.preventDefault();
          setSelectedIndex((i) => Math.max(i - 1, 0));
          break;
        case 'Enter':
          e.preventDefault();
          filtered[selectedIndex]?.onSelect();
          break;
        case 'Escape':
          e.preventDefault();
          onClose();
          break;
      }
    },
    [filtered, selectedIndex, onClose]
  );

  if (!open) return null;

  let flatIndex = -1;

  return (
    <div className="overlay-glass" onClick={onClose}>
      <div
        role="dialog" aria-label="Search workspace"
        className="overlay-glass-content"
        style={{ width: 560, maxWidth: '90vw' }}
        onClick={(e) => e.stopPropagation()}
      >
        {/* Search */}
        <input
          ref={inputRef}
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          onKeyDown={handleKeyDown}
          aria-label="Search commands and pages"
          placeholder="Search commands, pages..."
          style={{
            width: '100%', background: 'transparent', border: 'none',
            borderBottom: '1px solid rgba(66, 71, 84, 0.15)',
            padding: '1rem 1.25rem',
            fontFamily: 'var(--font-body)', fontSize: '1rem',
            color: 'var(--on-surface)', outline: 'none',
          }}
        />

        {/* Results */}
        <div ref={listRef} style={{ maxHeight: 320, overflowY: 'auto', padding: '0.5rem' }}>
          {filtered.length === 0 ? (
            <p style={{ textAlign: 'center', padding: '2rem', color: 'var(--outline)', fontSize: '0.875rem' }}>
              No results found
            </p>
          ) : (
            Object.entries(grouped).map(([section, items]) => (
              <div key={section}>
                <p style={{
                  padding: '0.75rem 1rem 0.25rem',
                  fontFamily: 'var(--font-mono)', fontSize: '0.6875rem',
                  fontWeight: 600, color: 'var(--outline)',
                  textTransform: 'uppercase', letterSpacing: '0.08em',
                }}>
                  {section}
                </p>
                {items.map((action) => {
                  flatIndex++;
                  const idx = flatIndex;
                  const selected = idx === selectedIndex;
                  return (
                    <button
                      key={action.id}
                      data-selected={selected}
                      onClick={action.onSelect}
                      onMouseEnter={() => setSelectedIndex(idx)}
                      style={{
                        display: 'flex', alignItems: 'center', gap: '0.75rem',
                        width: '100%', padding: '0.75rem 1rem',
                        background: selected ? 'var(--surface-container-high)' : 'transparent',
                        border: 'none', cursor: 'pointer',
                        fontSize: '0.875rem', color: 'var(--on-surface)',
                        fontFamily: 'var(--font-body)',
                        transition: 'background 100ms ease-out',
                      }}
                    >
                      <MaterialIcon name={action.icon} size={18} style={{ color: 'var(--outline)' } as React.CSSProperties} />
                      <span>{action.label}</span>
                    </button>
                  );
                })}
              </div>
            ))
          )}
        </div>

        {/* Footer */}
        <div style={{
          display: 'flex', alignItems: 'center', gap: '1rem',
          padding: '0 1rem', height: 36,
          borderTop: '1px solid rgba(66, 71, 84, 0.15)',
          fontFamily: 'var(--font-mono)', fontSize: '0.6875rem', color: 'var(--outline)',
        }}>
          <span>↑↓ navigate</span>
          <span>↵ select</span>
          <span>esc close</span>
        </div>
      </div>
    </div>
  );
}
