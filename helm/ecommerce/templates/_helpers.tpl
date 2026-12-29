{{/*
Common labels applied to every resource.
*/}}
{{- define "ecommerce.labels" -}}
app.kubernetes.io/part-of: ecommerce
app.kubernetes.io/managed-by: {{ .Release.Service }}
helm.sh/chart: {{ .Chart.Name }}-{{ .Chart.Version }}
{{- end }}

{{/*
Name of the Secret holding MySQL/Redis passwords.
Uses the chart-created Secret unless an existing one is configured
(e.g. synced from AWS Secrets Manager by External Secrets Operator).
*/}}
{{- define "ecommerce.secretName" -}}
{{- if .Values.secrets.existingSecret -}}
{{- .Values.secrets.existingSecret -}}
{{- else -}}
{{- printf "%s-secrets" .Release.Name -}}
{{- end -}}
{{- end }}
