import {
  SendIcon,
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
  | {
      type: "resend-verification"
      user: User
    }
  | {
      type: "bulk-status"
      users: User[]
      nextEnabled: boolean
    }
  | {
      type: "bulk-delete"
      users: User[]
    }

interface UserActionDialogProps {
  action: PendingUserAction | null
  isPending: boolean
  onOpenChange: (open: boolean) => void
  onConfirm: () => Promise<void>
}

interface ActionCopy {
  title: string
  description: string
  confirmLabel: string
  pendingLabel: string
  isDestructive: boolean
}

function getActionCopy(action: PendingUserAction | null): ActionCopy {
  if (!action) {
    return {
      title: "",
      description: "",
      confirmLabel: "Confirm",
      pendingLabel: "Applying...",
      isDestructive: false,
    }
  }

  switch (action.type) {
    case "role":
      return {
        title: `Change role to ${action.nextRole}?`,
        description: `${action.user.fullName} (${action.user.email}) will immediately be assigned the ${action.nextRole} role.`,
        confirmLabel: `Assign ${action.nextRole}`,
        pendingLabel: "Applying...",
        isDestructive: false,
      }
    case "status":
      return {
        title: action.nextEnabled
          ? "Re-enable user account?"
          : "Disable user account?",
        description: action.nextEnabled
          ? `${action.user.fullName} (${action.user.email}) will regain access to sign in with their account.`
          : `${action.user.fullName} (${action.user.email}) will be blocked from signing in and all active sessions will be revoked.`,
        confirmLabel: action.nextEnabled
          ? "Enable account"
          : "Disable account",
        pendingLabel: "Applying...",
        isDestructive: !action.nextEnabled,
      }
    case "delete":
      return {
        title: "Delete user account?",
        description: `${action.user.fullName} (${action.user.email}) will be permanently deleted and all active sessions and tokens will be revoked. This cannot be undone.`,
        confirmLabel: "Delete user",
        pendingLabel: "Deleting...",
        isDestructive: true,
      }
    case "resend-verification":
      return {
        title: "Resend verification email?",
        description: `Send a fresh email verification link to ${action.user.fullName} (${action.user.email}). Any previous verification link will be invalidated.`,
        confirmLabel: "Send email",
        pendingLabel: "Sending...",
        isDestructive: false,
      }
    case "bulk-status": {
      const count = action.users.length
      return {
        title: action.nextEnabled
          ? `Enable ${count} user${count === 1 ? "" : "s"}?`
          : `Disable ${count} user${count === 1 ? "" : "s"}?`,
        description: action.nextEnabled
          ? `${count} selected account${count === 1 ? "" : "s"} will regain access to sign in.`
          : `${count} selected account${count === 1 ? "" : "s"} will be disabled and signed out of all active sessions.`,
        confirmLabel: action.nextEnabled
          ? `Enable (${count})`
          : `Disable (${count})`,
        pendingLabel: "Applying...",
        isDestructive: !action.nextEnabled,
      }
    }
    case "bulk-delete": {
      const count = action.users.length
      return {
        title: `Delete ${count} user${count === 1 ? "" : "s"}?`,
        description: `${count} selected account${count === 1 ? "" : "s"} will be permanently deleted along with active sessions and tokens. This cannot be undone.`,
        confirmLabel: `Delete (${count})`,
        pendingLabel: "Deleting...",
        isDestructive: true,
      }
    }
  }
}

function renderActionIcon(action: PendingUserAction | null) {
  switch (action?.type) {
    case "delete":
    case "bulk-delete":
      return <Trash2Icon />
    case "resend-verification":
      return <SendIcon />
    case "status":
    case "bulk-status":
      return action.nextEnabled ? <UserCheckIcon /> : <UserXIcon />
    default:
      return <ShieldAlertIcon />
  }
}

/**
 * Confirmation modal for single and bulk user management actions.
 */
export function UserActionDialog({
  action,
  isPending,
  onOpenChange,
  onConfirm,
}: UserActionDialogProps) {
  const copy = getActionCopy(action)

  return (
    <AlertDialog open={action !== null} onOpenChange={onOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogMedia
            className={
              copy.isDestructive
                ? "bg-destructive/10 text-destructive"
                : "bg-primary/10 text-primary"
            }
          >
            {renderActionIcon(action)}
          </AlertDialogMedia>
          <AlertDialogTitle>{copy.title}</AlertDialogTitle>
          <AlertDialogDescription>{copy.description}</AlertDialogDescription>
        </AlertDialogHeader>

        <AlertDialogFooter>
          <AlertDialogCancel disabled={isPending}>Cancel</AlertDialogCancel>
          <AlertDialogAction
            variant={copy.isDestructive ? "destructive" : "default"}
            disabled={isPending}
            onClick={() => void onConfirm()}
          >
            {isPending && <Spinner />}
            {isPending ? copy.pendingLabel : copy.confirmLabel}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
