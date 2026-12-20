export interface HealthStatus {
  status: string
  components?: {
    db?: { status: string }
    redis?: { status: string }
  }
}
