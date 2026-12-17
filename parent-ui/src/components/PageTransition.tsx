import { useEffect, useRef, useState, type ReactNode } from 'react';

/**
 * Page transition wrapper: the old page fades out first, then the new page fades in with a small rise.
 * Only wraps the content in an animation container; page state is untouched.
 */
export default function PageTransition({ pageKey, children }: { pageKey: string; children: ReactNode }) {
  const [renderKey, setRenderKey] = useState(pageKey);
  const lastChildren = useRef<ReactNode>(children);
  if (pageKey === renderKey) lastChildren.current = children;
  const leaving = pageKey !== renderKey;

  useEffect(() => {
    if (!leaving) return;
    const timer = window.setTimeout(() => setRenderKey(pageKey), 150);
    return () => window.clearTimeout(timer);
  }, [leaving, pageKey]);

  return (
    <div key={renderKey} className={`page-stage ${leaving ? 'is-leaving' : 'is-entering'}`}>
      {leaving ? lastChildren.current : children}
    </div>
  );
}
