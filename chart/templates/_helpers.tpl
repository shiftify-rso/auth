{{- define "auth.labels" -}}
{{ include "auth.selectorLabels" . }}
app.kubernetes.io/part-of: shiftify
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
helm.sh/chart: {{ printf "%s-%s" .Chart.Name .Chart.Version }}
{{- end }}

{{- define "auth.selectorLabels" -}}
app.kubernetes.io/name: auth
{{- end }}

{{- define "auth.image" -}}
{{- if .Values.image.digest -}}
{{ .Values.image.repository }}@{{ .Values.image.digest }}
{{- else -}}
{{ .Values.image.repository }}:{{ .Values.image.tag | default .Chart.AppVersion }}
{{- end -}}
{{- end }}
