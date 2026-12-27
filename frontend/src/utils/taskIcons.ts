/** Icones de tasca de la maqueta aprovada (Prompt 17). El backend desa només la clau; les
 * tasques anteriors no en tenen cap i mostren una icona genèrica. */
export const TASK_ICON_KEYS = ['bed', 'plate', 'paw', 'book', 'shirt'] as const
export type TaskIconKey = (typeof TASK_ICON_KEYS)[number]

const TASK_ICON_COLORS: Record<TaskIconKey, string> = {
  bed: '#6C4DFF',
  plate: '#FF5D8F',
  paw: '#2ECC71',
  book: '#F5A623',
  shirt: '#2A2145',
}

export function isTaskIconKey(icon: string | null): icon is TaskIconKey {
  return TASK_ICON_KEYS.includes(icon as TaskIconKey)
}

export function taskIconColor(icon: string | null) {
  return isTaskIconKey(icon) ? TASK_ICON_COLORS[icon] : '#8A84AD'
}

/** Plantilles fixes: omplen el formulari, no venen de l'API ni es desen soles. */
export const TASK_TEMPLATES: { key: string; icon: TaskIconKey; points: number }[] = [
  { key: 'makeBed', icon: 'bed', points: 15 },
  { key: 'setTable', icon: 'plate', points: 10 },
  { key: 'clearTable', icon: 'plate', points: 10 },
  { key: 'walkDog', icon: 'paw', points: 20 },
  { key: 'foldClothes', icon: 'shirt', points: 15 },
  { key: 'homework', icon: 'book', points: 30 },
]
