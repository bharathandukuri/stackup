import { Navigate, createFileRoute } from "@tanstack/react-router"
import { useAuth } from "@/features/auth/context/auth-context"

export const Route = createFileRoute("/admin/users")({
  component: AdminUsersPage,
})

function AdminUsersPage() {
  const { isAuthenticated, hasRole } = useAuth()

  if (!isAuthenticated) {
    return <Navigate to="/login" replace />
  }

  if (!hasRole("ADMIN")) {
    return <Navigate to="/" replace />
  }

  return <div className="p-6">Admin users page</div>
}
