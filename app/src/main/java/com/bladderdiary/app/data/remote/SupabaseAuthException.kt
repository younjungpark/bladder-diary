package com.bladderdiary.app.data.remote

class SupabaseAuthException(val statusCode: Int, val errorCode: String?) :
    IllegalStateException("Supabase 인증 요청에 실패했습니다.")
