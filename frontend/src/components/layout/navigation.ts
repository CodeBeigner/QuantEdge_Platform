export const navItems = [
  { label: 'Qualification', icon: 'query_stats', path: '/dashboard', group: 'Research' },
  { label: 'Strategies', icon: 'layers', path: '/strategies', group: 'Research' },
  { label: 'Backtest lab', icon: 'science', path: '/backtest', group: 'Research' },
  { label: 'Strategy agents', icon: 'hub', path: '/agents', group: 'Research' },
  { label: 'Market depth', icon: 'candlestick_chart', path: '/trade', group: 'Trading' },
  { label: 'Paper trading', icon: 'account_balance_wallet', path: '/paper-trading', group: 'Trading' },
  { label: 'Trade Log', icon: 'receipt_long', path: '/trade-log', group: 'Trading' },
  { label: 'Risk limits', icon: 'shield', path: '/risk', group: 'Controls' },
  { label: 'Portfolio risk', icon: 'monitoring', path: '/risk-dashboard', group: 'Controls' },
  { label: 'Settings', icon: 'settings', path: '/settings', group: 'Controls' },
];

export const navGroups = [...new Set(navItems.map(item => item.group))];
