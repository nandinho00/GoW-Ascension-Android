/* SPDX-License-Identifier: MIT */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <jni.h>
#include <sched.h>
#include <stdio.h>
#include <unistd.h>
#include <vulkan/vulkan.h>

JNIEXPORT jlong JNICALL
Java_com_nandogaming_ascension_diagnostics_MainActivity_pageSize(JNIEnv *env, jclass type)
{
    (void)env; (void)type;
    return sysconf(_SC_PAGESIZE);
}

JNIEXPORT jint JNICALL
Java_com_nandogaming_ascension_diagnostics_MainActivity_cpuCount(JNIEnv *env, jclass type)
{
    (void)env; (void)type;
    cpu_set_t mask;
    if (sched_getaffinity(0, sizeof mask, &mask) == 0) return CPU_COUNT(&mask);
    return (jint)sysconf(_SC_NPROCESSORS_ONLN);
}

JNIEXPORT jstring JNICALL
Java_com_nandogaming_ascension_diagnostics_MainActivity_vulkanInfo(JNIEnv *env, jclass type)
{
    (void)type;
    char message[1024] = "Vulkan indisponível";
    void *library = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (!library) return (*env)->NewStringUTF(env, message);
    PFN_vkGetInstanceProcAddr get = (PFN_vkGetInstanceProcAddr)dlsym(library, "vkGetInstanceProcAddr");
    PFN_vkCreateInstance create = get ? (PFN_vkCreateInstance)get(VK_NULL_HANDLE, "vkCreateInstance") : NULL;
    PFN_vkEnumerateInstanceVersion version = get ?
        (PFN_vkEnumerateInstanceVersion)get(VK_NULL_HANDLE, "vkEnumerateInstanceVersion") : NULL;
    uint32_t api = VK_API_VERSION_1_0;
    if (version) version(&api);
    VkApplicationInfo app = {
        .sType = VK_STRUCTURE_TYPE_APPLICATION_INFO, .pApplicationName = "Ascension Runtime Test",
        .apiVersion = api >= VK_API_VERSION_1_2 ? VK_API_VERSION_1_2 : api
    };
    VkInstanceCreateInfo info = { .sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO, .pApplicationInfo = &app };
    VkInstance instance;
    if (create && create(&info, NULL, &instance) == VK_SUCCESS) {
        PFN_vkEnumeratePhysicalDevices list = (PFN_vkEnumeratePhysicalDevices)get(instance, "vkEnumeratePhysicalDevices");
        PFN_vkGetPhysicalDeviceProperties props = (PFN_vkGetPhysicalDeviceProperties)get(instance, "vkGetPhysicalDeviceProperties");
        PFN_vkGetPhysicalDeviceProperties2 props2 = (PFN_vkGetPhysicalDeviceProperties2)get(instance, "vkGetPhysicalDeviceProperties2");
        PFN_vkDestroyInstance destroy = (PFN_vkDestroyInstance)get(instance, "vkDestroyInstance");
        VkPhysicalDevice devices[8];
        uint32_t count = 8;
        VkResult result = list ? list(instance, &count, devices) : VK_ERROR_INITIALIZATION_FAILED;
        if ((result == VK_SUCCESS || result == VK_INCOMPLETE) && count && props) {
            VkPhysicalDeviceProperties p;
            props(devices[0], &p);
            VkPhysicalDeviceDriverProperties driver = { .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES };
            if (props2 && app.apiVersion >= VK_API_VERSION_1_2 && p.apiVersion >= VK_API_VERSION_1_2) {
                VkPhysicalDeviceProperties2 extended = { .sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2, .pNext = &driver };
                props2(devices[0], &extended);
            }
            snprintf(message, sizeof message, "%s · Vulkan %u.%u.%u\nDriver %s (0x%08x), fornecedor 0x%04x",
                     p.deviceName, VK_API_VERSION_MAJOR(p.apiVersion), VK_API_VERSION_MINOR(p.apiVersion),
                     VK_API_VERSION_PATCH(p.apiVersion), driver.driverName[0] ? driver.driverName : "sem nome",
                     p.driverVersion, p.vendorID);
        }
        if (destroy) destroy(instance, NULL);
    }
    dlclose(library);
    return (*env)->NewStringUTF(env, message);
}
