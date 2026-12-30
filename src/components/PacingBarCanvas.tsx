import { useEffect, useRef } from 'react';
import type { PacingStatus } from '../lib/budgetEngine';

interface PacingBarCanvasProps {
  spendFraction: number;
  paceFraction: number;
  status: PacingStatus;
}

export function PacingBarCanvas({ spendFraction, paceFraction, status }: PacingBarCanvasProps) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const dpr = window.devicePixelRatio || 2;
    const width = canvas.clientWidth || 300;
    const height = 18;
    canvas.width = Math.round(width * dpr);
    canvas.height = Math.round(height * dpr);

    const ctx = canvas.getContext('2d');
    if (!ctx) return;
    ctx.scale(dpr, dpr);
    ctx.clearRect(0, 0, width, height);

    const padX = 2;
    const trackW = width - padX * 2;
    const barH = 9;
    const barY = (height - barH) / 2;
    const radius = barH / 2;

    const roundRect = (x: number, y: number, w: number, h: number, r: number) => {
      const rr = Math.min(r, w / 2, h / 2);
      ctx.beginPath();
      ctx.moveTo(x + rr, y);
      ctx.arcTo(x + w, y, x + w, y + h, rr);
      ctx.arcTo(x + w, y + h, x, y + h, rr);
      ctx.arcTo(x, y + h, x, y, rr);
      ctx.arcTo(x, y, x + w, y, rr);
      ctx.closePath();
    };

    // Track
    ctx.fillStyle = 'rgba(255, 255, 255, 0.16)';
    roundRect(padX, barY, trackW, barH, radius);
    ctx.fill();

    // Spend fill
    const clampedSpend = Math.max(0, Math.min(1, spendFraction));
    if (clampedSpend > 0.005) {
      const fillW = Math.max(barH, Math.min(trackW, trackW * clampedSpend));
      const grad = ctx.createLinearGradient(padX, 0, padX + fillW, 0);
      if (status === 'ON_TRACK') {
        grad.addColorStop(0, '#16A34A');
        grad.addColorStop(1, '#22C55E');
      } else if (status === 'CAUTION') {
        grad.addColorStop(0, '#D97706');
        grad.addColorStop(1, '#F59E0B');
      } else {
        grad.addColorStop(0, '#DC2626');
        grad.addColorStop(1, '#EF4444');
      }
      ctx.fillStyle = grad;
      roundRect(padX, barY, fillW, barH, radius);
      ctx.fill();
    }

    // Crisp vertical pace marker tick
    const clampedPace = Math.max(0.02, Math.min(0.98, paceFraction));
    const tickX = padX + trackW * clampedPace;
    ctx.fillStyle = 'rgba(13, 14, 18, 0.72)';
    roundRect(tickX - 2.4, 1, 4.8, height - 2, 2.4);
    ctx.fill();

    ctx.fillStyle = '#FFFFFF';
    roundRect(tickX - 1.25, 1.5, 2.5, height - 3, 1.25);
    ctx.fill();
  }, [spendFraction, paceFraction, status]);

  return (
    <canvas
      ref={canvasRef}
      className="w-full h-[18px] block"
      aria-label="Budget pacing progress bar with vertical pace marker"
    />
  );
}
