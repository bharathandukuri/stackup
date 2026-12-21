import { format } from "date-fns"
import {
  CheckCircle2Icon,
  ClockIcon,
  CopyIcon,
  KeyRoundIcon,
  MailIcon,
  PencilIcon,
  SendIcon,
  ShieldCheckIcon,
  Trash2Icon,
  UserCheckIcon,
  UserCogIcon,
  UserXIcon,
  UsersIcon,
} from "lucide-react"
import { cn } from "cn"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog"
import { Separator } from "@/components/ui/separator"
import type { Role, User } from "@/features/auth/types/auth"
import type { PendingUserAction } from "@/features/users/components/user-action-dialog"
import { notify } from "@/lib/notify"

const ROLE_OPTIONS: readonly {
  role: Role
  label: string
  description: string
}[] = [
  {
    role: "CANDIDATE",
    label: "Candidate",
    description: "Takes assigned assessments and views own submissions.",
  },
  {
    role: "CREATOR",
    label: "Creator",
    description: "Creates and manages assessments and evaluates results.",
  },
  {
    role: "ADMIN",
    label: "Admin",
    description: "Full platform access including user and role management.",
  },
]

interface UserDetailDialogProps {
  user: User | null
  currentUserId?: string
  onOpenChange: (open: boolean) => void
  onRequestAction: (action: PendingUserAction) => void
  onEditUser: (user: User) => void
}

/**
 * Centered two-column modal for inspecting user metadata and managing role or access.
 */
export function UserDetailDialog({
  user,
  currentUserId,
  onOpenChange,
  onRequestAction,
  onEditUser,
}: UserDetailDialogProps) {
  const isSelf = Boolean(user && user.id === currentUserId)

  const handleCopyId = async () => {
    if (!user) {
      return
    }
    try {
      await navigator.clipboard.writeText(user.id)
      notify.success("Copied user ID", { description: user.id })
    } catch {
      notify.error("Could not copy user ID")
    }
  }

  return (
    <Dialog open={user !== null} onOpenChange={onOpenChange}>
      <DialogContent className="gap-0 overflow-hidden rounded-2xl p-0 sm:max-w-2xl">
        {user && (
          <div className="grid sm:grid-cols-[240px_1fr]">
            {/* Left column: identity & metadata */}
            <div className="flex flex-col justify-between gap-5 border-b border-border/70 bg-muted/25 p-5 sm:border-r sm:border-b-0">
              <div className="space-y-4">
                <DialogHeader className="gap-3">
                  <div className="flex items-center gap-3">
                    <span className="flex size-11 shrink-0 items-center justify-center rounded-xl bg-primary/12 text-sm font-semibold text-primary ring-1 ring-primary/20">
                      {user.fullName
                        .trim()
                        .split(/\s+/)
                        .slice(0, 2)
                        .map((part) => part[0]?.toUpperCase() ?? "")
                        .join("") || "?"}
                    </span>
                    <div className="min-w-0">
                      <div className="flex items-center gap-1.5">
                        <DialogTitle className="truncate font-heading text-base font-semibold">
                          {user.fullName}
                        </DialogTitle>
                        {isSelf && (
                          <Badge variant="secondary" className="h-4 px-1.5 text-[10px]">
                            You
                          </Badge>
                        )}
                      </div>
                      <DialogDescription className="mt-0.5 flex items-center gap-1.5 truncate text-xs">
                        <MailIcon className="size-3 shrink-0" />
                        <span className="truncate">{user.email}</span>
                      </DialogDescription>
                    </div>
                  </div>
                </DialogHeader>

                <div className="grid grid-cols-2 gap-2.5 text-xs sm:grid-cols-1">
                  <div className="flex items-center justify-between gap-2 rounded-xl border border-border/60 bg-background/70 px-3 py-2">
                    <span className="text-muted-foreground">Account</span>
                    <Badge variant={user.enabled ? "secondary" : "destructive"}>
                      {user.enabled ? <UserCheckIcon /> : <UserXIcon />}
                      {user.enabled ? "Active" : "Disabled"}
                    </Badge>
                  </div>

                  <div className="flex items-center justify-between gap-2 rounded-xl border border-border/60 bg-background/70 px-3 py-2">
                    <span className="text-muted-foreground">Email</span>
                    <Badge variant={user.emailVerified ? "secondary" : "outline"}>
                      {user.emailVerified ? (
                        <CheckCircle2Icon className="text-emerald-600 dark:text-emerald-400" />
                      ) : (
                        <ClockIcon />
                      )}
                      {user.emailVerified ? "Verified" : "Pending"}
                    </Badge>
                  </div>

                  <div className="flex items-center justify-between gap-2 rounded-xl border border-border/60 bg-background/70 px-3 py-2">
                    <span className="text-muted-foreground">Password</span>
                    <Badge
                      variant={user.mustChangePassword ? "outline" : "secondary"}
                    >
                      <KeyRoundIcon />
                      {user.mustChangePassword ? "Rotate" : "Current"}
                    </Badge>
                  </div>

                  <div className="flex items-center justify-between gap-2 rounded-xl border border-border/60 bg-background/70 px-3 py-2">
                    <span className="text-muted-foreground">Joined</span>
                    <span className="font-medium text-foreground">
                      {format(new Date(user.createdAt), "MMM d, yyyy")}
                    </span>
                  </div>
                </div>
              </div>

              <div className="space-y-2 border-t border-border/60 pt-3">
                <div className="flex items-center justify-between gap-2">
                  <div className="min-w-0">
                    <p className="text-[11px] text-muted-foreground">User ID</p>
                    <p className="truncate font-mono text-[11px] text-foreground">
                      {user.id}
                    </p>
                  </div>
                  <Button
                    type="button"
                    variant="ghost"
                    size="icon-sm"
                    className="rounded-lg"
                    aria-label="Copy user ID"
                    onClick={() => void handleCopyId()}
                  >
                    <CopyIcon />
                  </Button>
                </div>

                {isSelf && (
                  <p className="rounded-xl border border-border/70 bg-background/60 px-2.5 py-2 text-[11px] leading-snug text-muted-foreground">
                    Self-modification is disabled. Ask another administrator to
                    adjust your role or account status.
                  </p>
                )}
              </div>
            </div>

            {/* Right column: role assignment & access */}
            <div className="flex flex-col justify-between gap-5 p-5 sm:pr-6">
              <div className="space-y-3">
                <div>
                  <h3 className="text-sm font-medium text-foreground">
                    Role assignment
                  </h3>
                  <p className="text-xs text-muted-foreground">
                    {isSelf
                      ? "Your own administrator role cannot be edited here."
                      : "Select a role to update this user's permissions."}
                  </p>
                </div>

                <div className="space-y-2">
                  {ROLE_OPTIONS.map((option) => {
                    const isCurrent = user.role === option.role
                    const isLocked = isCurrent || isSelf

                    return (
                      <button
                        key={option.role}
                        type="button"
                        disabled={isLocked}
                        onClick={() =>
                          onRequestAction({
                            type: "role",
                            user,
                            nextRole: option.role,
                          })
                        }
                        className={cn(
                          "flex w-full items-start gap-3 rounded-xl border p-3 text-left transition-colors",
                          isCurrent
                            ? "border-primary/40 bg-primary/8"
                            : "border-border/80 bg-card/60",
                          !isLocked && "hover:bg-muted/50",
                          isLocked &&
                            (isCurrent
                              ? "cursor-default"
                              : "cursor-not-allowed opacity-45"),
                        )}
                      >
                        <span className="mt-0.5 flex size-7 shrink-0 items-center justify-center rounded-lg bg-muted text-foreground">
                          {option.role === "ADMIN" ? (
                            <ShieldCheckIcon className="size-4 text-primary" />
                          ) : option.role === "CREATOR" ? (
                            <UserCogIcon className="size-4" />
                          ) : (
                            <UsersIcon className="size-4" />
                          )}
                        </span>
                        <div className="min-w-0 flex-1 space-y-0.5">
                          <div className="flex items-center justify-between gap-2">
                            <span className="text-sm font-medium text-foreground">
                              {option.label}
                            </span>
                            {isCurrent && (
                              <Badge
                                variant="default"
                                className="h-4 px-1.5 text-[10px]"
                              >
                                Current
                              </Badge>
                            )}
                          </div>
                          <p className="text-xs text-muted-foreground">
                            {option.description}
                          </p>
                        </div>
                      </button>
                    )
                  })}
                </div>
              </div>

              <div className="space-y-3">
                <Separator />
                <div className="flex flex-col gap-3">
                  <div className="space-y-0.5">
                    <h3 className="text-sm font-medium text-foreground">
                      Account actions
                    </h3>
                    <p className="text-xs text-muted-foreground">
                      {isSelf
                        ? "Self-modification and deletion are disabled for your own account."
                        : "Edit profile fields, suspend access, or permanently delete this account."}
                    </p>
                  </div>

                  <div className="flex flex-wrap items-center gap-2">
                    <Button
                      type="button"
                      size="sm"
                      variant="outline"
                      className="rounded-xl"
                      disabled={isSelf}
                      onClick={() => onEditUser(user)}
                    >
                      <PencilIcon />
                      Edit user
                    </Button>

                    <Button
                      type="button"
                      size="sm"
                      variant={user.enabled ? "outline" : "default"}
                      className="rounded-xl"
                      disabled={isSelf}
                      onClick={() =>
                        onRequestAction({
                          type: "status",
                          user,
                          nextEnabled: !user.enabled,
                        })
                      }
                    >
                      {user.enabled ? <UserXIcon /> : <UserCheckIcon />}
                      {user.enabled ? "Disable" : "Enable"}
                    </Button>

                    {!user.emailVerified && !isSelf && (
                      <Button
                        type="button"
                        size="sm"
                        variant="outline"
                        className="rounded-xl"
                        onClick={() =>
                          onRequestAction({
                            type: "resend-verification",
                            user,
                          })
                        }
                      >
                        <SendIcon />
                        Resend verification
                      </Button>
                    )}

                    <Button
                      type="button"
                      size="sm"
                      variant="destructive"
                      className="ml-auto rounded-xl"
                      disabled={isSelf}
                      onClick={() =>
                        onRequestAction({
                          type: "delete",
                          user,
                        })
                      }
                    >
                      <Trash2Icon />
                      Delete
                    </Button>
                  </div>
                </div>
              </div>
            </div>
          </div>
        )}
      </DialogContent>
    </Dialog>
  )
}
