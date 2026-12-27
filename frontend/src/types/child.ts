export type WalletType = 'SPENDING' | 'SAVINGS' | 'GOAL'
export type TransactionType = 'CREDIT' | 'DEBIT'
export type MoneySourceType =
  | 'MONTHLY_ALLOWANCE'
  | 'TASK'
  | 'BONUS'
  | 'PENALTY'
  | 'PURCHASE'
  | 'SAVINGS_TRANSFER'
  | 'MANUAL_ADJUSTMENT'
  | 'SETTLEMENT'
  | 'REVERSAL'
  | 'GOAL_CONTRIBUTION'
  | 'DONATION'
  | 'TASK_PENALTY'
  | 'REDEMPTION'

export interface WalletResponse {
  spendingBalance: number
  savingsBalance: number
  total: number
  spendingPercentage: number
  allocatedGoalPercentage: number
  canLogExpenses: boolean
}

export type ExpenseStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export interface ExpenseResponse {
  id: string
  childId: string
  childName: string
  amount: number
  reason: string
  status: ExpenseStatus
  createdAt: string
}

export interface CreateExpenseRequest {
  amount: number
  reason: string
}

export interface MoneyTransactionResponse {
  id: string
  walletType: WalletType
  transactionType: TransactionType
  amount: number
  description: string | null
  sourceType: MoneySourceType
  createdAt: string
  goalName: string | null
}

export type SavingsGoalStatus = 'ACTIVE' | 'COMPLETED' | 'CANCELLED'

export interface SavingsGoalResponse {
  id: string
  name: string
  targetAmount: number
  allocationPercentage: number
  currentAmount: number
  imageUrl: string | null
  status: SavingsGoalStatus
  createdAt: string
  completedAt: string | null
}

export interface SavingsGoalInvitationResponse {
  id: string
  sourceGoalId: string
  goalName: string
  targetAmount: number
  allocationPercentage: number
  imageUrl: string | null
  inviterChildName: string
  createdAt: string
}

export interface ScreenTimeStatusResponse {
  baseMinutes: number
  availableMinutes: number
}

export type ChildTaskStatus = 'AVAILABLE' | 'PENDING' | 'APPROVED' | 'REJECTED' | 'CLAIMED_BY_OTHERS'

export interface ChildTaskResponse {
  id: string
  name: string
  description: string | null
  icon: string | null
  points: number
  status: ChildTaskStatus
  collaborative: boolean
  coAssignees: { childId: string; displayName: string }[]
  participantNames: string[]
}

export interface PointsStatusResponse {
  balance: number
}

export type RedemptionItemType = 'MONEY' | 'SCREEN_TIME' | 'ACTIVITY'

export interface RedemptionCatalogItem {
  id: string
  name: string
  icon: string | null
  itemType: RedemptionItemType
  pointsCost: number
  moneyAmount: number | null
  screenMinutes: number | null
}

export interface RedemptionResponse {
  id: string
  totalPoints: number
  balance: number
  createdAt: string
  items: {
    id: string
    name: string
    icon: string | null
    itemType: RedemptionItemType
    pointsCost: number
    moneyAmount: number | null
    screenMinutes: number | null
    status: 'PENDING' | 'DONE'
    resolvedAt: string | null
  }[]
}
