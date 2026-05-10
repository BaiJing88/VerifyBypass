-keepattributes *Annotation*
-keepattributes Signature
-keepattributes Exceptions
-keepattributes InnerClasses
-keepattributes EnclosingMethod

# Keep @Mod class and its annotated methods/fields
-keep @net.minecraftforge.fml.common.Mod class * {
    @net.minecraftforge.fml.common.Mod.EventHandler <methods>;
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent <methods>;
    public static <fields>;
}

# Keep SubscribeEvent methods in any class
-keepclassmembers class * {
    @net.minecraftforge.fml.common.eventhandler.SubscribeEvent <methods>;
}

# Keep CommandBase subclass methods
-keepclassmembers class * extends net.minecraft.command.CommandBase {
    public java.lang.String getName();
    public java.lang.String getUsage(net.minecraft.command.ICommandSender);
    public int getRequiredPermissionLevel();
    public void execute(net.minecraft.server.MinecraftServer, net.minecraft.command.ICommandSender, java.lang.String[]);
    public static void handleCommand(java.lang.String[]);
}

# Keep Minecraft/Forge libraries
-keep class net.minecraft.** { *; }
-keep class net.minecraftforge.** { *; }
-keep class org.lwjgl.** { *; }
-keep class com.google.gson.** { *; }
-keep class javax.crypto.** { *; }
-keep class java.security.** { *; }

# Keep ALL commercial mod classes (ProGuard cannot detect runtime usage via constructor / static calls)
-keep class com.example.verifybypass.** { *; }

# Obfuscate remaining mod code
-repackageclasses 'o'
-allowaccessmodification
-overloadaggressively
-dontwarn **
