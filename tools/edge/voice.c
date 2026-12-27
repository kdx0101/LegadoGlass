// Android arm64 JNI bridge. Called only on EdgeSpeech's single worker.
#include <jni.h>
typedef struct _object PyObject;
extern int Py_IsolatedFlag, Py_DontWriteBytecodeFlag;
extern void Py_SetPythonHome(const int *);
extern void Py_Initialize(void);
extern void *PyEval_SaveThread(void);
extern void PyEval_RestoreThread(void *);
extern int PyRun_SimpleString(const char *);
extern PyObject *PyImport_AddModule(const char *);
extern PyObject *PyObject_GetAttrString(PyObject *,const char *);
extern PyObject *PyObject_CallFunction(PyObject *,const char *,...);
extern int PyBytes_AsStringAndSize(PyObject *,char **,long *);
extern void Py_DecRef(PyObject *);
extern void PyErr_Clear(void);
static void *state;
static PyObject *render;
static int home[4096];

JNIEXPORT jbyteArray JNICALL Java_io_legado_app_model_EdgeSpeech_synthesize
(JNIEnv *env, jobject self, jstring root, jbyteArray request) {
    if (!state) {
        int n = (*env)->GetStringLength(env,root);
        if (n>=4096) return 0;
        const jchar *path = (*env)->GetStringChars(env,root,0);
        if (!path) return 0;
        for(int i=0;i<n;i++) home[i]=path[i];
        (*env)->ReleaseStringChars(env,root,path);
        Py_IsolatedFlag=1;
        Py_DontWriteBytecodeFlag=1;
        Py_SetPythonHome(home);
        Py_Initialize();
    } else PyEval_RestoreThread(state);
    jbyteArray result=0;
    if (!render && !PyRun_SimpleString("from ink_voice import render"))
        render=PyObject_GetAttrString(PyImport_AddModule("__main__"),"render");
    if (render) {
        jsize len=(*env)->GetArrayLength(env,request);
        jbyte *data=(*env)->GetByteArrayElements(env,request,0);
        if (data) {
            PyObject *audio=PyObject_CallFunction(render,"y#",data,(long)len);
            (*env)->ReleaseByteArrayElements(env,request,data,JNI_ABORT);
            if (audio) {
                char *bytes=0;
                long size=0;
                if (!PyBytes_AsStringAndSize(audio,&bytes,&size) && size>0 && size<=16777216) {
                    result=(*env)->NewByteArray(env,size);
                    if(result) (*env)->SetByteArrayRegion(env,result,0,size,(jbyte*)bytes);
                }
                Py_DecRef(audio);
            }
        }
    }
    PyErr_Clear();
    state=PyEval_SaveThread();
    return result;
}
