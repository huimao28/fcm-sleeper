package com.huimaotech.fcmsleeper

import android.os.Binder
import android.os.IBinder
import android.os.IInterface
import android.os.Parcel

interface IShellService : IInterface {
    fun execute(args: Array<String>): String
    fun queryFcmPackages(): String
    fun queryPackageStates(packages: Array<String>): String

    abstract class Stub : Binder(), IShellService {
        init { attachInterface(this, DESCRIPTOR) }
        override fun asBinder(): IBinder = this
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                INTERFACE_TRANSACTION -> { reply?.writeString(DESCRIPTOR); return true }
                EXECUTE -> { data.enforceInterface(DESCRIPTOR); val result=execute(data.createStringArray() ?: emptyArray()); reply?.writeNoException(); reply?.writeString(result); return true }
                QUERY_FCM_PACKAGES -> { data.enforceInterface(DESCRIPTOR); val result=queryFcmPackages(); reply?.writeNoException(); reply?.writeString(result); return true }
                QUERY_PACKAGE_STATES -> { data.enforceInterface(DESCRIPTOR); val result=queryPackageStates(data.createStringArray() ?: emptyArray()); reply?.writeNoException(); reply?.writeString(result); return true }
            }
            return super.onTransact(code, data, reply, flags)
        }
        companion object {
            private const val DESCRIPTOR = "com.huimaotech.fcmsleeper.IShellService"
            private const val EXECUTE = FIRST_CALL_TRANSACTION
            private const val QUERY_FCM_PACKAGES = FIRST_CALL_TRANSACTION + 1
            private const val QUERY_PACKAGE_STATES = FIRST_CALL_TRANSACTION + 2
            fun asInterface(b: IBinder?): IShellService? = if (b == null) null else
                b.queryLocalInterface(DESCRIPTOR) as? IShellService ?: Proxy(b)
        }
        private class Proxy(private val remote: IBinder) : IShellService {
            override fun asBinder() = remote
            override fun execute(args: Array<String>) = transact(EXECUTE) { it.writeStringArray(args) }
            override fun queryFcmPackages() = transact(QUERY_FCM_PACKAGES) {}
            override fun queryPackageStates(packages: Array<String>) = transact(QUERY_PACKAGE_STATES) { it.writeStringArray(packages) }
            private fun transact(code: Int, write: (Parcel) -> Unit): String {
                val d=Parcel.obtain(); val r=Parcel.obtain()
                try { d.writeInterfaceToken(DESCRIPTOR); write(d); check(remote.transact(code,d,r,0)) { "Binder transaction failed" }; r.readException(); return r.readString().orEmpty() }
                finally { d.recycle(); r.recycle() }
            }
        }
    }
}
