package dev.kotlingo.shell.bundle

import android.app.Application
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras

/**
 * Where a loaded app's `viewModel()` calls keep their ViewModels.
 *
 * One store per build: a rotation keeps the app's ViewModels (like a real app), a new build
 * starts with fresh ones whose classes come from the new code. Plain and AndroidViewModel
 * subclasses work; SavedStateHandle is not offered yet.
 */
class AppViewModels(private val application: Application) : ViewModelStoreOwner, HasDefaultViewModelProviderFactory {

    override val viewModelStore = ViewModelStore()

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory =
        ViewModelProvider.AndroidViewModelFactory.getInstance(application)

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras().apply { set(ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY, application) }

    fun clear() = viewModelStore.clear()
}
