package com.example.eldroid_draft.base

interface BaseView<T> {
    fun setPresenter(presenter: T)
    fun showError(message: String)
    fun showLoading()
    fun hideLoading()
}

interface BasePresenter {
    fun start()
    fun onDestroy()
}
