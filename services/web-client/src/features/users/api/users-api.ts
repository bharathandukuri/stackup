import type { MessageResponse, Role, User } from "@/features/auth/types/auth"
import apiClient from "@/lib/api-client"

export interface UserStats {
  total: number
  active: number
  disabled: number
  verified: number
  pending: number
  admins: number
  creators: number
  candidates: number
}

export interface UserPage {
  content: User[]
  page: number
  size: number
  totalElements: number
  totalPages: number
  first: boolean
  last: boolean
  stats: UserStats
}

export interface BulkUserActionResponse {
  affectedCount: number
}

export interface ListUsersParams {
  page: number
  size: number
  search?: string
  roles?: Role[]
  enabled?: boolean
  emailVerified?: boolean
  sortBy?: string
  sortDir?: "asc" | "desc"
}

export interface CreateUserInput {
  email: string
  password: string
  fullName: string
  role: Role
  emailVerified: boolean
  mustChangePassword: boolean
}

export interface UpdateUserInput {
  email: string
  fullName: string
  role: Role
  enabled: boolean
  emailVerified: boolean
  mustChangePassword: boolean
  password?: string
}

export async function listUsersApi(params: ListUsersParams): Promise<UserPage> {
  const queryParams: Record<string, unknown> = {
    page: params.page,
    size: params.size,
    sortBy: params.sortBy ?? "createdAt",
    sortDir: params.sortDir ?? "desc",
  }

  if (params.search && params.search.trim().length > 0) {
    queryParams.search = params.search.trim()
  }
  if (params.roles && params.roles.length > 0) {
    queryParams.roles = params.roles.join(",")
  }
  if (params.enabled !== undefined) {
    queryParams.enabled = params.enabled
  }
  if (params.emailVerified !== undefined) {
    queryParams.emailVerified = params.emailVerified
  }

  const { data } = await apiClient.get<UserPage>("/users", {
    params: queryParams,
  })
  return data
}

export async function getUserApi(userId: string): Promise<User> {
  const { data } = await apiClient.get<User>(`/users/${userId}`)
  return data
}

export async function createUserApi(input: CreateUserInput): Promise<User> {
  const { data } = await apiClient.post<User>("/users", input)
  return data
}

export async function updateUserApi(
  userId: string,
  input: UpdateUserInput,
): Promise<User> {
  const { data } = await apiClient.put<User>(`/users/${userId}`, input)
  return data
}

export async function resendUserVerificationApi(
  userId: string,
): Promise<MessageResponse> {
  const { data } = await apiClient.post<MessageResponse>(
    `/users/${userId}/resend-verification`,
  )
  return data
}

export async function deleteUserApi(userId: string): Promise<void> {
  await apiClient.delete(`/users/${userId}`)
}

export async function bulkUpdateUserStatusApi(
  ids: string[],
  enabled: boolean,
): Promise<BulkUserActionResponse> {
  const { data } = await apiClient.post<BulkUserActionResponse>(
    "/users/bulk/status",
    { ids, enabled },
  )
  return data
}

export async function bulkDeleteUsersApi(
  ids: string[],
): Promise<BulkUserActionResponse> {
  const { data } = await apiClient.post<BulkUserActionResponse>(
    "/users/bulk/delete",
    { ids },
  )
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
