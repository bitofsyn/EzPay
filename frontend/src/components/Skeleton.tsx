import React from "react";

interface SkeletonProps {
  className?: string;
}

// 기본 스켈레톤 박스
export const Skeleton: React.FC<SkeletonProps> = ({ className = "" }) => (
  <div className={`animate-pulse bg-gray-200 rounded ${className}`} />
);

// 계좌 카드 스켈레톤
export const AccountCardSkeleton: React.FC = () => (
  <div className="bg-white shadow-md rounded-2xl p-6 w-full max-w-lg">
    <div className="flex justify-between items-center">
      <div className="space-y-2">
        <Skeleton className="h-6 w-24" />
        <Skeleton className="h-4 w-32" />
      </div>
      <Skeleton className="h-8 w-28" />
    </div>
    <div className="mt-6">
      <Skeleton className="h-40 w-full" />
    </div>
  </div>
);

// 거래 내역 아이템 스켈레톤
export const TransactionItemSkeleton: React.FC = () => (
  <div className="flex justify-between items-center bg-gray-50 p-4 rounded-xl">
    <div className="flex items-center gap-2">
      <Skeleton className="h-5 w-5 rounded-full" />
      <div className="space-y-1">
        <Skeleton className="h-4 w-16" />
        <Skeleton className="h-3 w-20" />
      </div>
    </div>
    <Skeleton className="h-5 w-24" />
  </div>
);

// 거래 내역 리스트 스켈레톤
export const TransactionListSkeleton: React.FC<{ count?: number }> = ({ count = 5 }) => (
  <div className="space-y-4">
    {Array.from({ length: count }).map((_, i) => (
      <TransactionItemSkeleton key={i} />
    ))}
  </div>
);

export default Skeleton;
