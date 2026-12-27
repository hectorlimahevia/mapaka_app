import type { MoneySourceType, RedemptionItemType, SavingsGoalStatus, TransactionType, WalletType } from './child'

export type { ExpenseResponse, ExpenseStatus, CreateExpenseRequest, RedemptionCatalogItem, RedemptionItemType } from './child'

export interface GoalAllocationSummary {
  goalId: string
  name: string
  allocationPercentage: number
  currentAmount: number
  targetAmount: number
  status: SavingsGoalStatus
}

export interface CreateDonationRequest {
  amount: number
  donorName: string | null
  message: string | null
}

export interface ChildFamilySummary {
  childId: string
  displayName: string
  avatar: string | null
  avatarColor: string | null
  avatarIcon: string | null
  spendingBalance: number
  savingsBalance: number
  totalBalance: number
  pendingApprovalsCount: number
  goals: GoalAllocationSummary[]
  screenMinutes: number | null
  points: number
}

export interface FamilyMoneyTransactionResponse {
  id: string
  childId: string
  childDisplayName: string
  walletType: WalletType
  transactionType: TransactionType
  amount: number
  description: string | null
  sourceType: MoneySourceType
  createdAt: string
  goalName: string | null
}

export interface PendingApprovalResponse {
  taskCompletionId: string
  completionGroupId: string
  childId: string
  childName: string
  taskName: string
  rewardPoints: number
  completedAt: string
}

export interface NegativeBalanceSessionResponse {
  childId: string
  childName: string
  assignedSeconds: number
  occurredAt: string
}

export interface FamilySettings {
  taskApprovalRequired: boolean
  allowSavingsTransfer: boolean
  familyCode: string
}

export interface ChildDetailResponse {
  childId: string
  displayName: string
  avatar: string | null
  avatarColor: string | null
  avatarIcon: string | null
  age: number
  hasCustomAllowance: boolean
  allowanceMonthlyAmount: number | null
  allowanceSpendingPercentage: number | null
  allowanceSavingsPercentage: number | null
  screenBaseMinutes: number | null
  active: boolean
  deletable: boolean
  canLogExpenses: boolean
  biometricAllowed: boolean
}

export interface ScreenTagResponse {
  id: string
  token: string
  active: boolean
  createdAt: string
  url: string
}

export type RecurrenceType = 'NONE' | 'DAILY' | 'WEEKLY' | 'MONTHLY' | 'CUSTOM'

export interface TaskManagementResponse {
  id: string
  name: string
  description: string | null
  icon: string | null
  requiresApproval: boolean
  active: boolean
  recurrenceType: RecurrenceType
  points: number
  penaltyPoints: number
  assignedChildren: { childId: string; displayName: string }[]
}

export interface TaskRequest {
  name: string
  description: string | null
  icon: string | null
  requiresApproval: boolean
  recurrenceType: RecurrenceType
  points: number
  penaltyPoints: number
  childIds: string[]
}

export interface IncompleteTaskResponse {
  taskId: string
  taskName: string
  childId: string
  childDisplayName: string
  penaltyPoints: number
}

export interface AllowanceRuleResponse {
  id: string
  minAge: number
  maxAge: number
  monthlyAmount: number
  spendingPercentage: number
  savingsPercentage: number
}

export interface GeneralAllowanceRuleRequest {
  minAge: number
  maxAge: number
  monthlyAmount: number
  spendingPercentage: number
  savingsPercentage: number
}

export type AllowanceStatus = 'DRAFT' | 'CONFIRMED' | 'CANCELLED'

export interface AllowanceStatusResponse {
  generatedThisMonth: boolean
}

export interface MonthlyAllowanceResponse {
  id: string
  childId: string
  childDisplayName: string
  year: number
  month: number
  grossAmount: number
  spendingAmount: number
  savingsAmount: number
  status: AllowanceStatus
}

/** Lo que ha entrado a un hijo en un mes (no el saldo acumulado): total = paga base +
 * tareas + bonificaciones − penalizaciones = spending + savings + goals. */
export interface MonthlySummary {
  childId: string
  childDisplayName: string
  avatarColor: string | null
  avatarIcon: string | null
  year: number
  month: number
  current: boolean
  allowancePending: boolean
  total: number
  baseAllowance: number
  extraEarnings: number
  redemptions: number
  bonuses: number
  penalties: number
  spending: number
  savings: number
  goals: number
}

export type AdjustmentType = 'BONUS' | 'PENALTY'

export type AdjustmentDestination = 'RULE' | 'SPENDING' | 'SAVINGS' | 'CUSTOM'

export interface MoneyAdjustmentRequest {
  type: AdjustmentType
  amount: number
  reason: string
  destination?: AdjustmentDestination
  spendingAmount?: number
}

export interface MoneySplitPreviewPart {
  wallet: 'SPENDING' | 'SAVINGS' | 'GOAL'
  goalName: string | null
  amount: number
}

export interface MoneySplitPreview {
  parts: MoneySplitPreviewPart[]
}

export interface ScreenTimeAdjustmentRequest {
  type: AdjustmentType
  minutes: number
  reason: string
}

export interface RedemptionCatalogRequest {
  name: string
  icon: string | null
  itemType: RedemptionItemType
  pointsCost: number
  moneyAmount: number | null
  screenMinutes: number | null
}

export interface PendingActivity {
  id: string
  name: string
  icon: string | null
  childId: string
  childDisplayName: string
  createdAt: string
}
