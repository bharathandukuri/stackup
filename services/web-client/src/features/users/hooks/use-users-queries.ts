import {
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query"
import type { Role } from "@/features/auth/types/auth"
import {
  bulkDeleteUsersApi,
  bulkUpdateUserStatusApi,
  createUserApi,
  deleteUserApi,
  listUsersApi,
  resendUserVerificationApi,
  updateUserApi,
  updateUserRoleApi,
  updateUserStatusApi,
  type CreateUserInput,
  type ListUsersParams,
  type UpdateUserInput,
} from "@/features/users/api/users-api"
import { queryKeys } from "@/lib/query-keys"

export function useUsersQuery(params: ListUsersParams, enabled = true) {
  const normalizedKey = {
    page: params.page,
    size: params.size,
    search: params.search?.trim() || "",
    roles: params.roles && params.roles.length > 0 ? [...params.roles].sort() : [],
    enabled: params.enabled ?? null,
    emailVerified: params.emailVerified ?? null,
    sortBy: params.sortBy ?? "createdAt",
    sortDir: params.sortDir ?? "desc",
  }

  return useQuery({
    queryKey: queryKeys.users.list(normalizedKey),
    queryFn: () => listUsersApi(params),
    placeholderData: keepPreviousData,
    enabled,
  })
}

export function useCreateUserMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (input: CreateUserInput) => {
      const created = await createUserApi(input)
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.root })
      return created
    },
  })
}

export function useUpdateUserMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      userId,
      input,
    }: {
      userId: string
      input: UpdateUserInput
    }) => {
      const updatedUser = await updateUserApi(userId, input)
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.root })
      return updatedUser
    },
  })
}

export function useResendUserVerificationMutation() {
  return useMutation({
    mutationFn: (userId: string) => resendUserVerificationApi(userId),
  })
}

export function useDeleteUserMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (userId: string) => {
      await deleteUserApi(userId)
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.root })
    },
  })
}

export function useBulkUpdateUserStatusMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      ids,
      enabled,
    }: {
      ids: string[]
      enabled: boolean
    }) => {
      const result = await bulkUpdateUserStatusApi(ids, enabled)
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.root })
      return result
    },
  })
}

export function useBulkDeleteUsersMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async (ids: string[]) => {
      const result = await bulkDeleteUsersApi(ids)
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.root })
      return result
    },
  })
}

export function useUpdateUserRoleMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({ userId, role }: { userId: string; role: Role }) => {
      const updatedUser = await updateUserRoleApi(userId, role)
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.root })
      return updatedUser
    },
  })
}

export function useUpdateUserStatusMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({
      userId,
      enabled,
    }: {
      userId: string
      enabled: boolean
    }) => {
      const updatedUser = await updateUserStatusApi(userId, enabled)
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.root })
      return updatedUser
    },
  })
}
