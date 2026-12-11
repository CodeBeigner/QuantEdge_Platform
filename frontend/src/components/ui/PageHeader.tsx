interface PageHeaderProps {
  title: string;
  subtitle: string;
  children?: React.ReactNode;
}

export function PageHeader({ title, subtitle, children }: PageHeaderProps) {
  return (
    <header className="page-header">
      <div><h1>{title}</h1><p className="subtitle">{subtitle}</p></div>
      {children && <div className="page-actions">{children}</div>}
    </header>
  );
}
