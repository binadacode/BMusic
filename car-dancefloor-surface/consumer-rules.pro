-keep class it.vfsfitvnm.vimusic.car.surface.BlendCarAppService { *; }
-keep class it.vfsfitvnm.vimusic.car.surface.BlendCarSession { *; }
-keep class it.vfsfitvnm.vimusic.car.surface.BlendDanceFloorCarScreen { *; }

# Keep AndroidX Car App Library protocol models, reflective no-arg constructors, fields,
# and Binder/Bundler classes so R8 release builds do not break Android Auto host handshake
# or NavigationTemplate/SurfaceContainer serialization.
-keep class androidx.car.app.annotations.CarProtocol
-keep @androidx.car.app.annotations.CarProtocol class * {
    <fields>;
    <init>(...);
}
-keep class androidx.car.app.AppInfo { *; }
-keep class androidx.car.app.HandshakeInfo { *; }
-keep class androidx.car.app.FailureResponse { *; }
-keep class androidx.car.app.SurfaceContainer { *; }
-keep class androidx.car.app.SessionInfo { *; }
-keep class androidx.car.app.CarAppBinder { *; }
-keep class androidx.car.app.serialization.** { *; }
-keep class androidx.car.app.model.** { *; }
-keep class androidx.car.app.navigation.model.** { *; }
-keep class androidx.car.app.constraints.** { *; }
-keep class androidx.car.app.** extends android.os.IInterface { *; }
-keep class androidx.core.graphics.drawable.IconCompat {
    <fields>;
    <init>(...);
}
