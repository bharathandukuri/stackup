import {
  ShieldAlertIcon,
  Trash2Icon,
  UserCheckIcon,
  UserXIcon,
} from "lucide-react"
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogMedia,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Spinner } from "@/components/ui/spinner"
import type { Role, User } from "@/features/auth/types/auth"

export type PendingUserAction =
  | {
      type: "role"
      user: User
      nextRole: Role
    }
  | {
      type: "status"
      user: User
      nextEnabled: boolean
    }
  | {
      type: "delete"
      user: User
    }

interface UserActionDialogProps {
  action: PendingUserAction | null
  isPending: boolean
  onOpenChange: (open: boolean) => void
  onConfirm: () => Promise<void>
}

/**
 * Confirmation modal for role changes, account disable/enable, and permanent deletion.
 */
export function UserActionDialog({
  action,
  isPending,
  onOpenChange,
  onConfirm,
}: UserActionDialogProps) {
  const isDestructive =
    action?.type === "delete" ||
    (action?.type === "status" && !action.nextEnabled)

  const title = !action
    ? ""
    : action.type === "delete"
      ? "Delete user account?"
      : action.type === "role"
        ? `Change role to ${action.nextRole}?`
        : action.nextEnabled
          ? "Re-enable user account?"
          : "Disable user account?"

  const description = !action
    ? ""
    : action.type === "delete"
      ? `${action.user.fullName} (${action.user.email}) will be permanently deleted and all active sessions and tokens will be revoked. This cannot be undone.`
      : action.type === "role"
        ? `${action.user.fullName} (${action.user.email}) will immediately be assigned the ${action.nextRole} role.`
        : action.nextEnabled
          ? `${action.user.fullName} (${action.user.email}) will regain access to sign in with their account.`
          : `${action.user.fullName} (${action.user.email}) will be blocked from signing in and all active sessions will be revoked.`

  const confirmLabel = !action
    ? "Confirm"
    : action.type === "delete"
      ? "Delete user"
      : action.type === "role"
        ? `Assign ${action.nextRole}`
        : action.nextEnabled
          ? "Enable account"
          : "Disable account"

  return (
    <AlertDialog open={action !== null} onOpenChange={onOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogMedia
            className={
              isDestructive
                ? "bg-destructive/10 text-destructive"
                : "bg-primary/10 text-primary"
            }
          >
            {action?.type === "delete" ? (
              <Trash2Icon />
            ) : action?.type === "status" ? (
              action.nextEnabled ? (
                <UserCheckIcon />
              ) : (
                <UserXIcon />
              )
            ) : (
              <ShieldAlertIcon />
            )}
          </AlertDialogMedia>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          <AlertDialogDescription>{description}</AlertDialogDescription>
        </AlertDialogHeader>

        <AlertDialogFooter>
          <AlertDialogCancel disabled={isPending}>Cancel</AlertDialogCancel>
          <AlertDialogAction
            variant={isDestructive ? "destructive" : "default"}
            disabled={isPending}
            onClick={() => void onConfirm()}
          >
            {isPending && <Spinner />}
            {isPending
              ? action?.type === "delete"
                ? "Deleting..."
                : "Applying..."
              : confirmLabel}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
