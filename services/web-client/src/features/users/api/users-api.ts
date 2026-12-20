import type { Role, User } from "@/features/auth/types/auth"
import apiClient from "@/lib/api-client"

export async function listUsersApi(): Promise<User[]> {
  const { data } = await apiClient.get<User[]>("/users")
  return data
}

export async function updateUserRoleApi(
  userId: string,
  role: Role,
): Promise<User> {
  const { data } = await apiClient.patch<User>(`/users/${userId}/role`, {
    role,
  })
  return data
}

export async function updateUserStatusApi(
  userId: string,
  enabled: boolean,
): Promise<User> {
  const { data } = await apiClient.patch<User>(`/users/${userId}/status`, {
    enabled,
  })
  return data
}
