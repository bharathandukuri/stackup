import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import type { Role, User } from "@/features/auth/types/auth"
import {
  listUsersApi,
  updateUserRoleApi,
  updateUserStatusApi,
} from "@/features/users/api/users-api"
import { queryKeys } from "@/lib/query-keys"

export function useUsersQuery(enabled = true) {
  return useQuery({
    queryKey: queryKeys.users.all,
    queryFn: listUsersApi,
    enabled,
  })
}

export function useUpdateUserRoleMutation() {
  const queryClient = useQueryClient()

  return useMutation({
    mutationFn: async ({ userId, role }: { userId: string; role: Role }) => {
      const updatedUser = await updateUserRoleApi(userId, role)
      queryClient.setQueryData<User[]>(queryKeys.users.all, (previous) =>
        previous?.map((user) =>
          user.id === updatedUser.id ? updatedUser : user,
        ),
      )
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.all })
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
      queryClient.setQueryData<User[]>(queryKeys.users.all, (previous) =>
        previous?.map((user) =>
          user.id === updatedUser.id ? updatedUser : user,
        ),
      )
      await queryClient.invalidateQueries({ queryKey: queryKeys.users.all })
      return updatedUser
    },
  })
}
